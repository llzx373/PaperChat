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
import android.webkit.MimeTypeMap
import com.paperchat.data.AttachmentKind
import com.paperchat.data.attachments.DocumentTextExtractor.DocumentText
import com.paperchat.data.reader.ReaderArticle
import com.paperchat.data.reader.ReaderArticleRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class AttachmentProcessor(
    context: Context,
    private val store: AttachmentStore,
) {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver

    /**
     * R-06：文档文本提取的唯一实现，与资料架共用；这里只保留「聊天附件」特有的
     * 图片 / PDF 扫描页渲染分支。
     */
    private val textExtractor = DocumentTextExtractor(appContext)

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
        /** 当前草稿还能再收多少张图片；扫描 PDF 只渲染放得下的页数。 */
        maxImages: Int = MAX_TOTAL_IMAGES,
    ): ImportOutcome = withContext(Dispatchers.IO) {
        val drafts = mutableListOf<DraftAttachment>()
        val failures = mutableListOf<String>()
        val notices = mutableListOf<String>()
        var remainingImages = maxImages.coerceAtLeast(0)

        uris.forEach { uri ->
            runCatching {
                importDocument(conversationId, uri, supportsVision, notices, remainingImages)
            }.onSuccess { imported ->
                imported.forEach { draft ->
                    drafts += draft.copy(sortOrder = drafts.size)
                }
                remainingImages = (remainingImages - imported.count {
                    AttachmentKind.isImage(it.kind)
                }).coerceAtLeast(0)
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

    /**
     * R-13：把阅读页渲染出的当前页保存为草稿图片附件。
     *
     * 输入是阅读页压好的 JPEG 字节（长边 ≤ 1,568px、质量 85）；这里再按附件管道统一
     * 校验体积、必要时降质 / 降采样，最终单张 ≤ 3MB。文件名由调用方给出
     * （`文件名 · 第 N 页`），不占文档配额。
     */
    suspend fun importPdfPage(
        conversationId: String,
        pageBytes: ByteArray,
        fileName: String,
    ): DraftAttachment = withContext(Dispatchers.IO) {
        val decoded = pageBytes
            .takeIf { it.isNotEmpty() }
            ?.let { data -> BitmapFactory.decodeByteArray(data, 0, data.size) }
            ?: error("页面图片解析失败")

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
            fileName = fileName.trim().ifBlank { "PDF 页面" },
            mimeType = SEND_IMAGE_MIME,
            sizeBytes = saved.file.length(),
            localPath = saved.file.absolutePath,
            sendPath = saved.file.absolutePath,
            width = saved.width,
            height = saved.height,
        )
    }

    /**
     * R-15A：把来源阅读页的整篇文章写成文档草稿。
     *
     * `.md` 文件保存完整正文（最多 100,000 字），`extractedText` 只取前 40,000 字，
     * 与现有 PDF / DOCX 附件一致；`sendPath = null`，发送走提取文本。
     */
    suspend fun importReaderArticle(
        conversationId: String,
        article: ReaderArticle,
    ): DraftAttachment = withContext(Dispatchers.IO) {
        val bytes = article.text.toByteArray(Charsets.UTF_8)
        require(bytes.isNotEmpty()) { "正文为空，无法加入" }
        require(bytes.size <= MAX_FILE_BYTES) { "文件超过 20MB" }

        val file = store.newFile(conversationId, "md")
        try {
            file.writeBytes(bytes)
            DraftAttachment(
                id = UUID.randomUUID().toString(),
                kind = AttachmentKind.DOCUMENT,
                fileName = ReaderArticleRules.fileName(article.title),
                mimeType = "text/markdown",
                sizeBytes = file.length(),
                localPath = file.absolutePath,
                sendPath = null,
                extractedText = ReaderArticleRules.extractedText(article.text),
                textTruncated = ReaderArticleRules.isTruncated(
                    text = article.text,
                    sourceTruncated = article.truncated,
                ),
            )
        } catch (error: Exception) {
            file.delete()
            throw error
        }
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
        maxImages: Int,
    ): List<DraftAttachment> {
        confirmSize(uri)

        val displayName = fileNameOf(uri) ?: "文件"
        val mime = resolver.getType(uri) ?: mimeFromName(displayName)
        val extension = extensionOf(mime, displayName).lowercase()

        if (mime.startsWith("image/") || extension in IMAGE_EXTENSIONS) {
            if (!supportsVision) error("当前模型不支持图片输入")
            if (maxImages <= 0) error("图片数量已达上限")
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
                    maxImages = maxImages,
                )

                extension == "docx" || mime == DOCX_MIME -> {
                    val extracted = textExtractor.extractDocument(file, "docx", DOCX_MIME)
                    notices += extracted.notices
                    listOf(documentDraft(file, displayName, DOCX_MIME, extracted))
                }

                // CSV 必须在 text/* 之前：text/csv 也以 text/ 开头，先判纯文本会丢表格结构。
                extension == "csv" || mime in AttachmentMimeTypes.CSV_MIME_TYPES -> {
                    val extracted = textExtractor.extractDocument(file, "csv", mime)
                    notices += extracted.notices
                    listOf(
                        documentDraft(
                            file,
                            displayName,
                            AttachmentMimeTypes.canonicalMime(extension, mime) ?: "text/plain",
                            extracted,
                        ),
                    )
                }

                extension == "xlsx" || mime == XLSX_MIME -> {
                    val extracted = textExtractor.extractDocument(file, "xlsx", mime)
                    notices += extracted.notices
                    listOf(
                        documentDraft(
                            file,
                            displayName,
                            AttachmentMimeTypes.canonicalMime(extension, mime) ?: "text/plain",
                            extracted,
                        ),
                    )
                }

                extension == "pptx" || mime == PPTX_MIME -> {
                    val extracted = textExtractor.extractDocument(file, "pptx", mime)
                    notices += extracted.notices
                    listOf(
                        documentDraft(
                            file,
                            displayName,
                            AttachmentMimeTypes.canonicalMime(extension, mime) ?: "text/plain",
                            extracted,
                        ),
                    )
                }

                extension in TEXT_EXTENSIONS || mime.startsWith("text/") -> {
                    val format = if (extension == "md" || extension == "markdown" ||
                        mime == "text/markdown"
                    ) {
                        "md"
                    } else {
                        "txt"
                    }
                    val extracted = textExtractor.extractDocument(file, format, mime)
                    notices += extracted.notices
                    listOf(
                        documentDraft(
                            file,
                            displayName,
                            if (format == "md") "text/markdown" else "text/plain",
                            extracted,
                        ),
                    )
                }

                else -> error("暂不支持该文件类型")
            }
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    /**
     * R-06：文档附件统一由 [DocumentTextExtractor] 的提取结果构造。
     *
     * `fileName` / `mimeType` / `sizeBytes` 取原文件，`localPath` 指向导入时复制的副本，
     * `sendPath` 为空（发送走提取文本），`width` / `height` 为空。
     */
    private fun documentDraft(
        file: File,
        displayName: String,
        mime: String,
        extracted: DocumentText,
    ): DraftAttachment = DraftAttachment(
        id = UUID.randomUUID().toString(),
        kind = AttachmentKind.DOCUMENT,
        fileName = displayName,
        mimeType = mime,
        sizeBytes = file.length(),
        localPath = file.absolutePath,
        sendPath = null,
        width = null,
        height = null,
        extractedText = extracted.text,
        textTruncated = extracted.truncated,
    )

    private fun importPdf(
        conversationId: String,
        file: File,
        displayName: String,
        supportsVision: Boolean,
        notices: MutableList<String>,
        maxImages: Int,
    ): List<DraftAttachment> {
        val pdf = textExtractor.readPdf(file)
        notices += pdf.notices

        if (pdf.hasTextLayer) {
            val (limited, truncated) = DocumentTextDensity.limitText(pdf.text)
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
        if (maxImages <= 0) {
            error("图片数量已达上限，无法加入扫描版 PDF")
        }

        val pages = renderPdfPages(conversationId, file, displayName, maxImages)
        if (pages.isEmpty()) error("PDF 页面渲染失败")
        notices += "扫描版 PDF 已转为 ${pages.size} 页图片发送"
        // R-13：不再删除源 PDF。额外保留一个文档附件用于阅读原文；它计入文档数量、
        // 不占图片配额。正文明确写出本次实际发送的页数，避免模型以为收到了全部页。
        val document = DraftAttachment(
            id = UUID.randomUUID().toString(),
            kind = AttachmentKind.DOCUMENT,
            fileName = displayName,
            mimeType = PDF_MIME,
            sizeBytes = file.length(),
            localPath = file.absolutePath,
            sendPath = null,
            extractedText = "扫描版 PDF，共 ${pdf.pageCount} 页，本次已发送 ${pages.size} 页图片。" +
                "原始文件保留用于阅读。",
            textTruncated = false,
            sortOrder = pages.size,
        )
        return pages + document
    }

    private fun renderPdfPages(
        conversationId: String,
        file: File,
        displayName: String,
        maxPages: Int,
    ): List<DraftAttachment> {
        val pages = mutableListOf<DraftAttachment>()
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val count = minOf(renderer.pageCount, MAX_PDF_PAGES, maxPages.coerceAtLeast(0))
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
        } catch (error: Exception) {
            // 已写出的页图还没有对应 DB 行；失败时必须一起清掉，否则成为孤儿文件。
            pages.forEach { store.deleteFile(it.localPath) }
            throw error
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

    private fun confirmSize(uri: Uri) {
        val size = querySize(uri) ?: return
        if (size > MAX_FILE_BYTES) error("文件超过 20MB")
    }

    private fun querySize(uri: Uri): Long? = UriMetadata.size(resolver, uri)

    private fun fileNameOf(uri: Uri): String? = UriMetadata.fileName(resolver, uri)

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
        const val MAX_PDF_PAGES = DocumentTextDensity.MAX_PDF_PAGES
        const val MAX_TEXT_CHARS = DocumentTextDensity.MAX_TEXT_CHARS
        const val MAX_FILE_BYTES = 20L * 1024 * 1024
        const val TARGET_LONG_EDGE = 1568
        const val JPEG_QUALITY = 85
        const val MIN_JPEG_QUALITY = 55
        const val MAX_IMAGE_BYTES = 3L * 1024 * 1024
        const val PDF_TEXT_CHARS_PER_PAGE = DocumentTextDensity.PDF_TEXT_CHARS_PER_PAGE

        const val SEND_IMAGE_MIME = "image/jpeg"
        const val PDF_MIME = AttachmentMimeTypes.PDF
        const val DOCX_MIME = AttachmentMimeTypes.DOCX
        const val CSV_MIME = AttachmentMimeTypes.CSV
        const val XLSX_MIME = AttachmentMimeTypes.XLSX
        const val PPTX_MIME = AttachmentMimeTypes.PPTX

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif")
        private val TEXT_EXTENSIONS = setOf("txt", "md", "markdown")
    }
}
