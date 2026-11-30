package com.paperchat.data.attachments

import android.content.Context
import com.paperchat.data.attachments.office.CsvParser
import com.paperchat.data.attachments.office.OfficeTextDecoder
import com.paperchat.data.attachments.office.ParsedOfficeDocument
import com.paperchat.data.attachments.office.PptxParser
import com.paperchat.data.attachments.office.XlsxParser
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

/**
 * 文档文本提取的单一实现（R-06 从 [AttachmentProcessor] 抽出）。
 *
 * 聊天附件与资料架共用：资料架导入只做「复制 + 哈希 + 调这里」，不再复制一套解析代码。
 * PDF 的文本层判定走 [DocumentTextDensity]，扫描版由调用方决定是转图片发送（聊天）
 * 还是拒绝入库（资料架）。
 */
class DocumentTextExtractor(context: Context) {
    private val appContext = context.applicationContext

    /** 一份文档提取后的文本与结构信息。 */
    data class DocumentText(
        val format: String,
        val text: String,
        val truncated: Boolean,
        val pageCount: Int? = null,
        val notices: List<String> = emptyList(),
    )

    /** PDF 文本层读取结果；[hasTextLayer] 为 false 表示扫描版。 */
    data class PdfText(
        val pageCount: Int,
        val text: String,
        val hasTextLayer: Boolean,
        val notices: List<String> = emptyList(),
    )

    /**
     * 读取 PDF 前 [DocumentTextDensity.MAX_PDF_PAGES] 页的文本层。
     *
     * 不渲染页面：聊天附件在扫描版时另外走 `PdfRenderer`，资料架直接拒绝。
     *
     * 用户提供的 PDF 可能畸形或超大，因此解析受 [PdfParseBudget] 约束：
     * 超过 20MB 直接拒绝，输出超过上限或耗时超过 [PdfParseBudget.MAX_MILLIS]
     * 抛 [PdfParseBudgetException]（消息可直接给用户看）。
     *
     * @throws PdfParseBudgetException 解析超时 / 输出超长 / 文件超过 20MB。
     */
    fun readPdf(file: File): PdfText {
        PDFBoxResourceLoader.init(appContext)
        if (file.length() > PdfParseBudget.MAX_PDF_BYTES) {
            throw PdfParseBudgetException(PdfParseBudget.TOO_LARGE_MESSAGE)
        }

        // 预算从打开文档算起：`PDDocument.load` 无法中断（不碰 Thread.stop），
        // 但加载一返回就先检查一次，避免「慢加载 + 慢提取」叠加占住 IO 线程。
        val budget = PdfParseBudget()
        val pageCount: Int
        val text: String
        PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { document ->
            pageCount = document.numberOfPages
            if (pageCount <= 0) error("PDF 没有页面")
            budget.check()
            val pageLimit = minOf(pageCount, DocumentTextDensity.MAX_PDF_PAGES)
            text = BudgetedTextStripper(budget).apply {
                startPage = 1
                endPage = pageLimit
            }.getText(document)
        }

        val notices = if (pageCount > DocumentTextDensity.MAX_PDF_PAGES) {
            listOf("PDF 共 $pageCount 页，已读取前 ${DocumentTextDensity.MAX_PDF_PAGES} 页")
        } else {
            emptyList()
        }
        return PdfText(
            pageCount = pageCount,
            text = text,
            hasTextLayer = DocumentTextDensity.hasTextLayer(pageCount, text),
            notices = notices,
        )
    }

    /**
     * 非 PDF 文档的统一提取入口。
     *
     * @throws ScannedPdfException PDF 没有文本层；资料架据此拒绝入库。
     * @throws OfficeFormatException Word / 表格 / 演示文稿结构无法解析。
     */
    fun extractDocument(file: File, format: String, mimeType: String?): DocumentText =
        when (format) {
            "pdf" -> {
                val pdf = readPdf(file)
                if (!pdf.hasTextLayer) throw ScannedPdfException(pdf.pageCount)
                val (limited, truncated) = DocumentTextDensity.limitText(pdf.text)
                DocumentText(
                    format = "pdf",
                    text = limited,
                    truncated = truncated,
                    pageCount = pdf.pageCount,
                    notices = pdf.notices,
                )
            }

            "docx" -> {
                val text = extractDocx(file)
                val (limited, truncated) = DocumentTextDensity.limitText(text)
                DocumentText("docx", limited, truncated)
            }

            "csv" -> office("csv", CsvParser.parse(file.readBytes()))
            "xlsx" -> office("xlsx", XlsxParser.parse(file))
            "pptx" -> office("pptx", PptxParser.parse(file))

            "md" -> plain(mimeType ?: "text/markdown", file)
            else -> plain(mimeType ?: "text/plain", file)
        }

    private fun office(format: String, parsed: ParsedOfficeDocument): DocumentText {
        val (limited, limitedByLimit) = DocumentTextDensity.limitText(parsed.text)
        return DocumentText(
            format = format,
            text = limited,
            truncated = parsed.truncated || limitedByLimit,
            notices = parsed.notices,
        )
    }

    private fun plain(mimeType: String, file: File): DocumentText {
        val bytes = file.inputStream().use { it.readBytes() }
        val text = OfficeTextDecoder.decode(bytes)
        val (limited, truncated) = DocumentTextDensity.limitText(text)
        return DocumentText(
            format = if (mimeType == "text/markdown") "md" else "txt",
            text = limited,
            truncated = truncated,
        )
    }

    /** Word 文档正文：`w:p` 段落 × `w:t` 文本节点。 */
    fun extractDocx(file: File): String {
        val documentXml = readZipEntry(file, "word/document.xml", MAX_DOCX_XML_BYTES)
            ?: error("无法解析 Word 文档")
        val text = extractDocxText(documentXml)
        if (text.isBlank()) error("Word 文档中没有可读取的文字")
        return text
    }

    private fun extractDocxText(xml: String): String {
        val paragraphRegex = Regex("<w:p(?:\\s[^>]*)?>(.*?)</w:p>", RegexOption.DOT_MATCHES_ALL)
        val textRegex = Regex("<w:t(?:\\s[^>]*)?>(.*?)</w:t>", RegexOption.DOT_MATCHES_ALL)

        val builder = StringBuilder()
        paragraphRegex.findAll(xml).forEach { paragraph ->
            val body = paragraph.groupValues[1]
                .replace(Regex("<w:tab\\s*/>"), "\t")
                .replace(Regex("<w:br\\s*/>"), "\n")
            val line = textRegex.findAll(body)
                .joinToString("") { unescapeXml(it.groupValues[1]) }
            if (line.isNotBlank()) {
                builder.append(line.trimEnd()).append('\n')
            }
        }
        return builder.toString().trim()
    }

    private fun readZipEntry(file: File, name: String, maxBytes: Int): String? {
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == name) {
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8 * 1024)
                    var total = 0
                    while (total < maxBytes) {
                        val read = zip.read(buffer)
                        if (read <= 0) break
                        val take = minOf(read, maxBytes - total)
                        output.write(buffer, 0, take)
                        total += take
                    }
                    return output.toByteArray().toString(Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        return null
    }

    private fun unescapeXml(text: String): String {
        val numeric = Regex("&#(x?)([0-9a-fA-F]+);").replace(text) { match ->
            val code = runCatching {
                if (match.groupValues[1].isEmpty()) {
                    match.groupValues[2].toInt()
                } else {
                    match.groupValues[2].toInt(16)
                }
            }.getOrNull()
            if (code != null && code in 0..0x10FFFF) String(Character.toChars(code)) else match.value
        }
        return numeric
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }

    companion object {
        private const val MAX_DOCX_XML_BYTES = 12 * 1024 * 1024
    }
}

/** PDF 没有文本层（扫描版）；资料架据此拒绝入库。 */
class ScannedPdfException(val pageCount: Int) : Exception("PDF 没有文本层")
