package com.paperchat.data.attachments

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.paperchat.data.AttachmentKind
import com.paperchat.data.attachments.office.CsvParser
import com.paperchat.data.attachments.office.OfficeTextDecoder
import com.paperchat.data.attachments.office.ParsedOfficeDocument
import com.paperchat.data.attachments.office.PptxParser
import com.paperchat.data.attachments.office.XlsxParser
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.roundToInt

class AttachmentProcessor(
    context: Context,
    private val store: AttachmentStore,
) {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver

    suspend fun importImages(
        conversationId: String,
        uris: List<Uri>,
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val drafts = mutableListOf<DraftAttachment>()
        val failures = mutableListOf<String>()

        uris.forEach { uri ->
            runCatching {
                importImage(conversationId, uri, fileNameOf(uri) ?: "图片")
            }.onSuccess { draft ->
                drafts += draft.copy(sortOrder = drafts.size)
            }.onFailure { error ->
                failures += error.message ?: "图片读取失败"
            }
        }

        ImportOutcome(drafts = drafts, failures = failures)
    }

    suspend fun importDocuments(
        conversationId: String,
        uris: List<Uri>,
        supportsVision: Boolean,
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val drafts = mutableListOf<DraftAttachment>()
        val failures = mutableListOf<String>()
        val notices = mutableListOf<String>()

        uris.forEach { uri ->
            runCatching {
                importDocument(conversationId, uri, supportsVision, notices)
            }.onSuccess { imported ->
                imported.forEach { draft ->
                    drafts += draft.copy(sortOrder = drafts.size)
                }
            }.onFailure { error ->
                failures += error.message ?: "文件读取失败"
            }
        }

        ImportOutcome(drafts = drafts, failures = failures, notices = notices)
    }

    /**
     * 把静态地图字节保存为草稿图片附件（FR-MAP-14）。
     *
     * 输入是网络字节，所以用 [BitmapFactory] 解码而不是 ImageDecoder；解码后按
     * [TARGET_LONG_EDGE] 等比缩放，再复用 [writeJpeg] 的质量 / 体积压缩。静态图原样保存，
     * 不裁剪水印与审图号，也不生成缩略图。
     */
    suspend fun importMapSnapshot(
        conversationId: String,
        bytes: ByteArray,
        fileName: String = "地图快照",
    ): DraftAttachment = withContext(Dispatchers.IO) {
        val decoded = bytes
            .takeIf { it.isNotEmpty() }
            ?.let { data -> BitmapFactory.decodeByteArray(data, 0, data.size) }
            ?: error("地图图片解析失败")

        val longest = max(decoded.width, decoded.height)
        val bitmap = if (longest > TARGET_LONG_EDGE) {
            val scale = TARGET_LONG_EDGE.toFloat() / longest
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).roundToInt().coerceAtLeast(1),
                (decoded.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== decoded) decoded.recycle()
            scaled
        } else {
            decoded
        }

        val saved = writeJpeg(conversationId, bitmap)
        DraftAttachment(
            id = UUID.randomUUID().toString(),
            kind = AttachmentKind.IMAGE,
            fileName = mapSnapshotFileName(fileName),
            mimeType = SEND_IMAGE_MIME,
            sizeBytes = saved.file.length(),
            localPath = saved.file.absolutePath,
            sendPath = saved.file.absolutePath,
            width = saved.width,
            height = saved.height,
        )
    }

    private fun mapSnapshotFileName(base: String): String {
        val name = base.trim().ifBlank { "地图快照" }
        val lower = name.lowercase()
        return if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) name else "$name.jpg"
    }

    fun cleanupOrphans(knownPaths: Set<String>) {
        store.cleanupOrphans(knownPaths)
    }

    fun deleteDraft(draft: DraftAttachment) {
        store.deleteFile(draft.localPath)
        if (draft.sendPath != draft.localPath) {
            store.deleteFile(draft.sendPath)
        }
    }

    private fun importImage(
        conversationId: String,
        uri: Uri,
        displayName: String,
    ): DraftAttachment {
        confirmSize(uri)

        val mime = resolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
        val original = store.newFile(conversationId, extensionOf(mime, displayName))
        try {
            resolver.openInputStream(uri)?.use { input ->
                original.outputStream().use { output -> input.copyTo(output) }
            } ?: error("无法读取图片")
            if (original.length() > MAX_FILE_BYTES) {
                error("图片超过 20MB")
            }

            val bitmap = decodeScaledBitmap(uri)
            val saved = writeJpeg(conversationId, bitmap)

            return DraftAttachment(
                id = UUID.randomUUID().toString(),
                kind = AttachmentKind.IMAGE,
                fileName = displayName,
                mimeType = SEND_IMAGE_MIME,
                sizeBytes = original.length(),
                localPath = original.absolutePath,
                sendPath = saved.file.absolutePath,
                width = saved.width,
                height = saved.height,
            )
        } catch (error: Exception) {
            original.delete()
            throw error
        }
    }

    private fun importDocument(
        conversationId: String,
        uri: Uri,
        supportsVision: Boolean,
        notices: MutableList<String>,
    ): List<DraftAttachment> {
        confirmSize(uri)

        val displayName = fileNameOf(uri) ?: "文件"
        val mime = resolver.getType(uri) ?: mimeFromName(displayName)
        val extension = extensionOf(mime, displayName).lowercase()

        if (mime.startsWith("image/") || extension in IMAGE_EXTENSIONS) {
            if (!supportsVision) error("当前模型不支持图片输入")
            return listOf(importImage(conversationId, uri, displayName))
        }

        val file = store.newFile(conversationId, extension)
        try {
            resolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            } ?: error("无法读取文件")
            if (file.length() > MAX_FILE_BYTES) {
                error("文件超过 20MB")
            }

            return when {
                mime == PDF_MIME || extension == "pdf" -> importPdf(
                    conversationId = conversationId,
                    file = file,
                    displayName = displayName,
                    supportsVision = supportsVision,
                    notices = notices,
                )

                extension == "docx" || mime == DOCX_MIME -> listOf(
                    importDocx(file, displayName),
                )

                // CSV 必须在 text/* 之前：text/csv 也以 text/ 开头，先判纯文本会丢表格结构。
                extension == "csv" || mime in AttachmentMimeTypes.CSV_MIME_TYPES -> {
                    val parsed = file.inputStream().use { input ->
                        CsvParser.parse(input.readBytes())
                    }
                    notices += parsed.notices
                    listOf(officeDraft(file, displayName, mime, extension, parsed))
                }

                extension == "xlsx" || mime == XLSX_MIME -> {
                    val parsed = XlsxParser.parse(file)
                    notices += parsed.notices
                    listOf(officeDraft(file, displayName, mime, extension, parsed))
                }

                extension == "pptx" || mime == PPTX_MIME -> {
                    val parsed = PptxParser.parse(file)
                    notices += parsed.notices
                    listOf(officeDraft(file, displayName, mime, extension, parsed))
                }

                extension in TEXT_EXTENSIONS || mime.startsWith("text/") ->
                    listOf(importPlainText(file, displayName))

                else -> error("暂不支持该文件类型")
            }
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    private fun importPlainText(file: File, displayName: String): DraftAttachment {
        val bytes = file.inputStream().use { it.readBytes() }
        val text = decodeText(bytes)
        val (limited, truncated) = limitText(text)
        return DraftAttachment(
            id = UUID.randomUUID().toString(),
            kind = AttachmentKind.DOCUMENT,
            fileName = displayName,
            mimeType = "text/plain",
            sizeBytes = file.length(),
            localPath = file.absolutePath,
            extractedText = limited,
            textTruncated = truncated,
        )
    }

    private fun importDocx(file: File, displayName: String): DraftAttachment {
        val documentXml = readZipEntry(file, "word/document.xml", MAX_DOCX_XML_BYTES)
            ?: error("无法解析 Word 文档")
        val text = extractDocxText(documentXml)
        if (text.isBlank()) error("Word 文档中没有可读取的文字")
        val (limited, truncated) = limitText(text)
        return DraftAttachment(
            id = UUID.randomUUID().toString(),
            kind = AttachmentKind.DOCUMENT,
            fileName = displayName,
            mimeType = DOCX_MIME,
            sizeBytes = file.length(),
            localPath = file.absolutePath,
            extractedText = limited,
            textTruncated = truncated,
        )
    }

    /**
     * R-10：CSV / XLSX / PPTX 统一产出文档附件。
     *
     * `fileName` / `mimeType` / `sizeBytes` 取原文件，`localPath` 指向导入时复制的副本，
     * `sendPath` 为空（发送走提取文本），`width` / `height` 为空；截断标记由解析结果与
     * 40,000 字上限共同决定。
     */
    private fun officeDraft(
        file: File,
        displayName: String,
        mime: String?,
        extension: String,
        parsed: ParsedOfficeDocument,
    ): DraftAttachment {
        val (limited, limitedByLimit) = limitText(parsed.text)
        return DraftAttachment(
            id = UUID.randomUUID().toString(),
            kind = AttachmentKind.DOCUMENT,
            fileName = displayName,
            mimeType = AttachmentMimeTypes.canonicalMime(extension, mime) ?: "text/plain",
            sizeBytes = file.length(),
            localPath = file.absolutePath,
            sendPath = null,
            width = null,
            height = null,
            extractedText = limited,
            textTruncated = parsed.truncated || limitedByLimit,
        )
    }

    private fun importPdf(
        conversationId: String,
        file: File,
        displayName: String,
        supportsVision: Boolean,
        notices: MutableList<String>,
    ): List<DraftAttachment> {
        PDFBoxResourceLoader.init(appContext)

        val pageCount: Int
        val text: String
        PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { document ->
            pageCount = document.numberOfPages
            if (pageCount <= 0) error("PDF 没有页面")
            val pageLimit = minOf(pageCount, MAX_PDF_PAGES)
            text = PDFTextStripper().apply {
                startPage = 1
                endPage = pageLimit
            }.getText(document)
        }

        val readablePages = minOf(pageCount, MAX_PDF_PAGES)
        if (pageCount > MAX_PDF_PAGES) {
            notices += "PDF 共 $pageCount 页，已读取前 $MAX_PDF_PAGES 页"
        }

        val trimmed = text.trim()
        if (trimmed.length >= readablePages * PDF_TEXT_CHARS_PER_PAGE) {
            val (limited, truncated) = limitText(text)
            return listOf(
                DraftAttachment(
                    id = UUID.randomUUID().toString(),
                    kind = AttachmentKind.DOCUMENT,
                    fileName = displayName,
                    mimeType = PDF_MIME,
                    sizeBytes = file.length(),
                    localPath = file.absolutePath,
                    extractedText = limited,
                    textTruncated = truncated,
                ),
            )
        }

        if (!supportsVision) {
            error("扫描版 PDF 需要图片能力，当前模型不支持")
        }

        val pages = renderPdfPages(conversationId, file, displayName)
        if (pages.isEmpty()) error("PDF 页面渲染失败")
        notices += "扫描版 PDF 已转为 ${pages.size} 页图片发送"
        file.delete()
        return pages
    }

    private fun renderPdfPages(
        conversationId: String,
        file: File,
        displayName: String,
    ): List<DraftAttachment> {
        val pages = mutableListOf<DraftAttachment>()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val count = minOf(renderer.pageCount, MAX_PDF_PAGES)
                repeat(count) { index ->
                    renderer.openPage(index).use { page ->
                        val scale = minOf(
                            1f,
                            TARGET_LONG_EDGE.toFloat() / max(page.width, page.height),
                        )
                        val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                        val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(bitmap).drawColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val saved = writeJpeg(conversationId, bitmap)
                            pages += DraftAttachment(
                                id = UUID.randomUUID().toString(),
                                kind = AttachmentKind.IMAGE,
                                fileName = "$displayName · 第 ${index + 1} 页",
                                mimeType = SEND_IMAGE_MIME,
                                sizeBytes = saved.file.length(),
                                localPath = saved.file.absolutePath,
                                sendPath = saved.file.absolutePath,
                                width = saved.width,
                                height = saved.height,
                                sortOrder = pages.size,
                            )
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
        }
        return pages
    }

    private fun decodeScaledBitmap(uri: Uri): Bitmap {
        val source = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val longest = max(width, height)
            if (longest > TARGET_LONG_EDGE) {
                val scale = TARGET_LONG_EDGE.toFloat() / longest
                decoder.setTargetSize(
                    (width * scale).roundToInt().coerceAtLeast(1),
                    (height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }

    private fun writeJpeg(conversationId: String, source: Bitmap): SavedJpeg {
        var bitmap = source
        val output = store.newFile(conversationId, "jpg")
        try {
            var quality = JPEG_QUALITY
            while (true) {
                output.outputStream().use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                }
                if (output.length() <= MAX_IMAGE_BYTES) {
                    val saved = SavedJpeg(output, bitmap.width, bitmap.height)
                    bitmap.recycle()
                    return saved
                }

                if (quality > MIN_JPEG_QUALITY) {
                    quality -= 15
                    continue
                }

                val longest = max(bitmap.width, bitmap.height)
                if (longest <= 640) error("图片压缩后仍然超过 3MB")
                val scaled = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * 0.8f).roundToInt().coerceAtLeast(1),
                    (bitmap.height * 0.8f).roundToInt().coerceAtLeast(1),
                    true,
                )
                if (scaled !== bitmap) bitmap.recycle()
                bitmap = scaled
                quality = JPEG_QUALITY
            }
        } catch (error: Exception) {
            output.delete()
            throw error
        }
    }

    private data class SavedJpeg(
        val file: File,
        val width: Int,
        val height: Int,
    )

    private fun decodeText(bytes: ByteArray): String = OfficeTextDecoder.decode(bytes)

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

    private fun limitText(text: String): Pair<String, Boolean> {
        val cleaned = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        return if (cleaned.length <= MAX_TEXT_CHARS) {
            cleaned to false
        } else {
            cleaned.take(MAX_TEXT_CHARS) to true
        }
    }

    private fun confirmSize(uri: Uri) {
        val size = querySize(uri) ?: return
        if (size > MAX_FILE_BYTES) error("文件超过 20MB")
    }

    private fun querySize(uri: Uri): Long? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else null
            } else {
                null
            }
        }
    }.getOrNull()

    private fun fileNameOf(uri: Uri): String? {
        val queried = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index)?.takeIf { it.isNotBlank() } else null
                } else {
                    null
                }
            }
        }.getOrNull()
        // 部分提供方（含 file:// 测试路径）没有 DISPLAY_NAME 行，退回 URI 末段，
        // 否则 .csv / .xlsx / .pptx 会丢掉扩展名、无法按扩展名兜底识别。
        return queried ?: uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
    }

    private fun extensionOf(mime: String, fileName: String): String {
        val fromName = fileName.substringAfterLast('.', "")
            .lowercase()
            .takeIf { it.length in 1..8 && it.all(Char::isLetterOrDigit) }
        if (fromName != null) return fromName
        return MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
    }

    private fun mimeFromName(fileName: String): String {
        AttachmentMimeTypes.fromFileName(fileName)?.let { return it }
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(extension) ?: "application/octet-stream"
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
        const val MAX_IMAGES = 4
        const val MAX_TOTAL_IMAGES = 10
        const val MAX_PDF_PAGES = 10
        const val MAX_TEXT_CHARS = 40_000
        const val MAX_FILE_BYTES = 20L * 1024 * 1024
        const val TARGET_LONG_EDGE = 1568
        const val JPEG_QUALITY = 85
        const val MIN_JPEG_QUALITY = 55
        const val MAX_IMAGE_BYTES = 3L * 1024 * 1024
        const val PDF_TEXT_CHARS_PER_PAGE = 30

        const val SEND_IMAGE_MIME = "image/jpeg"
        const val PDF_MIME = AttachmentMimeTypes.PDF
        const val DOCX_MIME = AttachmentMimeTypes.DOCX
        const val CSV_MIME = AttachmentMimeTypes.CSV
        const val XLSX_MIME = AttachmentMimeTypes.XLSX
        const val PPTX_MIME = AttachmentMimeTypes.PPTX

        private const val MAX_DOCX_XML_BYTES = 12 * 1024 * 1024

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif")
        private val TEXT_EXTENSIONS = setOf("txt", "md", "markdown")
    }
}
