package com.paperchat.data.library

import com.paperchat.data.attachments.AttachmentMimeTypes
import com.paperchat.data.attachments.FileExtensions
import com.paperchat.data.reader.ReaderUrls
import java.io.File
import java.security.MessageDigest
import java.util.HexFormat

/**
 * R-06 资料架的纯逻辑规则：格式识别、扩展名清洗、配额、显示名、备份 entry 与 SHA-256。
 *
 * 全部放在这里而不是散在仓储 / 页面里，是为了让 JVM 单测能直接覆盖——资料架的边界
 * （20MB、500 份、1GB、120 字）是这一功能最容易回归的部分。
 */
object LibraryRules {
    /** 单份资料上限，与附件管道一致。 */
    const val MAX_FILE_BYTES = 20L * 1024 * 1024

    /** 资料架软上限：份数与总大小。达到后拒绝导入，不自动删除旧资料。 */
    const val MAX_DOCUMENTS = 500
    const val MAX_TOTAL_BYTES = 1L * 1024 * 1024 * 1024

    /** 一次导入最多选择的文件数。 */
    const val MAX_IMPORT_FILES = 10

    const val MAX_DISPLAY_NAME_CHARS = 120
    const val MAX_FILE_NAME_CHARS = 255
    const val MAX_TEXT_CHARS = 40_000
    const val MAX_SOURCE_URL_CHARS = 2_048

    /** 扫描版 PDF 的统一拒绝文案。 */
    const val SCANNED_PDF_MESSAGE = "未提取到文字，扫描版请直接在会话中发送"
    const val EMPTY_TEXT_MESSAGE = "未提取到文字"

    /** 支持的资料格式；顺序即选择器过滤顺序。 */
    val SUPPORTED_FORMATS = listOf("pdf", "docx", "txt", "md", "csv", "xlsx", "pptx")

    /** 资料架文件根目录名（`filesDir/library/`）。 */
    const val ROOT_NAME = "library"

    private val HASH_PATTERN = Regex("^[0-9a-f]{64}$")

    enum class Quota {
        OK,
        MAX_DOCUMENTS,
        MAX_BYTES,
    }

    /** 扩展名清洗：与 `AttachmentStore.newFile` 同源，≤ 12 位字母数字，失败回退 `bin`。 */
    fun sanitizeExtension(raw: String): String = FileExtensions.sanitize(raw)

    /** 文件名（可带扩展名）→ 资料格式；不认识返回 null。 */
    fun formatOf(fileName: String, mimeType: String? = null): String? {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        when (extension) {
            "pdf", "docx", "txt", "csv", "xlsx", "pptx" -> return extension
            "md", "markdown" -> return "md"
        }
        return when (mimeType?.trim()?.lowercase()) {
            "application/pdf" -> "pdf"
            AttachmentMimeTypes.DOCX.lowercase() -> "docx"
            "text/plain" -> "txt"
            "text/markdown" -> "md"
            in AttachmentMimeTypes.CSV_MIME_TYPES -> "csv"
            AttachmentMimeTypes.XLSX.lowercase() -> "xlsx"
            AttachmentMimeTypes.PPTX.lowercase() -> "pptx"
            else -> null
        }
    }

    fun mimeTypeOf(format: String): String = when (format) {
        "pdf" -> AttachmentMimeTypes.PDF
        "docx" -> AttachmentMimeTypes.DOCX
        "csv" -> AttachmentMimeTypes.CSV
        "xlsx" -> AttachmentMimeTypes.XLSX
        "pptx" -> AttachmentMimeTypes.PPTX
        "md" -> "text/markdown"
        else -> "text/plain"
    }

    /** 列表徽标文字：PDF / DOCX / TXT / MD / CSV / XLSX / PPTX。 */
    fun badge(format: String): String = format.uppercase()

    /** 名称默认取文件名去扩展名；同名可并存（哈希不同）。 */
    fun defaultDisplayName(fileName: String): String {
        val name = fileName.trim()
        val withoutExtension = name.substringBeforeLast('.', name).trim()
        val base = withoutExtension.ifBlank { name }
        return truncateDisplayName(base)
    }

    /** 显示名截断到 120 字；空白时回退「未命名资料」。 */
    fun truncateDisplayName(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return "未命名资料"
        return trimmed.take(MAX_DISPLAY_NAME_CHARS)
    }

    fun isValidDisplayName(name: String): Boolean {
        val trimmed = name.trim()
        return trimmed.length in 1..MAX_DISPLAY_NAME_CHARS
    }

    /** 配额判定：份数与总大小都算软上限，任一超出即拒绝。 */
    fun quota(
        documentCount: Int,
        totalBytes: Long,
        incomingBytes: Long,
        incomingCount: Int = 1,
    ): Quota = when {
        documentCount + incomingCount > MAX_DOCUMENTS -> Quota.MAX_DOCUMENTS
        totalBytes + incomingBytes > MAX_TOTAL_BYTES -> Quota.MAX_BYTES
        else -> Quota.OK
    }

    fun quotaMessage(quota: Quota): String? = when (quota) {
        Quota.OK -> null
        Quota.MAX_DOCUMENTS -> "资料架已满（$MAX_DOCUMENTS 份），请先删除部分资料"
        Quota.MAX_BYTES -> "资料架已满（1GB），请先删除部分资料"
    }

    /** 备份内路径：`library/<id>/original.<ext>`，不使用本地绝对路径。 */
    fun backupEntry(id: String, extension: String): String =
        "library/$id/original.${sanitizeExtension(extension)}"

    /** 备份 entry 是否属于资料架。 */
    fun isLibraryEntry(entry: String): Boolean =
        entry.startsWith("$ROOT_NAME/") && !entry.contains("\\") && !entry.contains("..")

    fun isContentHash(value: String): Boolean = HASH_PATTERN.matches(value.lowercase())

    /**
     * R-15B：网页来源 URL 规范化。
     *
     * 只接受 HTTP / HTTPS、无用户名密码、长度不超过 [MAX_SOURCE_URL_CHARS]；
     * 非法值返回 null，备份恢复与资料架显示都按「没有来源」处理。
     */
    fun safeSourceUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > MAX_SOURCE_URL_CHARS) return null
        return ReaderUrls.normalize(trimmed)
    }

    /** 资料架行副标题用的域名；解析失败返回 null。 */
    fun sourceHost(sourceUrl: String?): String? =
        sourceUrl?.let { ReaderUrls.parse(it)?.host }

    /** 同一内容哈希只保留一份；返回 true 表示应作为「已存在」跳过。 */
    fun isDuplicate(contentHash: String, existing: String?): Boolean =
        existing != null && existing.equals(contentHash, ignoreCase = true)

    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return HexFormat.of().formatHex(digest)
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }

    /** LIKE 模式：搜索只匹配名称，转义 `%` `_` `\`，避免把通配符当用户输入。 */
    fun likePattern(query: String): String {
        val escaped = query
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return "%$escaped%"
    }
}
