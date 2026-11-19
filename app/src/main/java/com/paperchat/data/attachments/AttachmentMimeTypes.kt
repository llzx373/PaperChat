package com.paperchat.data.attachments

/**
 * R-10：附件 MIME 与扩展名的单一来源。
 *
 * 选择器过滤（`ChatScreen`）、`mimeFromName` 兜底与 [AttachmentProcessor] 的分支都从这里
 * 取值；只改一处会导致「能选中但被拒绝」或「扩展名认得出、选择器里看不到」。
 */
object AttachmentMimeTypes {
    const val PDF = "application/pdf"
    const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val CSV = "text/csv"
    const val CSV_ALTERNATE = "text/comma-separated-values"
    const val CSV_APPLICATION = "application/csv"
    const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    const val PPTX =
        "application/vnd.openxmlformats-officedocument.presentationml.presentation"

    /** 三种 CSV MIME 都按 CSV 解析；不同文件提供方给的不一样。 */
    val CSV_MIME_TYPES = setOf(CSV, CSV_ALTERNATE, CSV_APPLICATION)

    /** 扩展名 → MIME。只覆盖有专门解析分支的格式，其余交给 `MimeTypeMap`。 */
    fun fromFileName(fileName: String): String? =
        when (fileName.substringAfterLast('.', "").lowercase()) {
            "pdf" -> PDF
            "docx" -> DOCX
            "txt" -> "text/plain"
            "md", "markdown" -> "text/markdown"
            "csv" -> CSV
            "xlsx" -> XLSX
            "pptx" -> PPTX
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> null
        }

    fun canonicalForExtension(extension: String): String? = when (extension.lowercase()) {
        "pdf" -> PDF
        "docx" -> DOCX
        "csv" -> CSV
        "xlsx" -> XLSX
        "pptx" -> PPTX
        "txt" -> "text/plain"
        "md", "markdown" -> "text/markdown"
        else -> null
    }

    /**
     * 附件 `mimeType` 取原文件提供的值；提供方给的是 `application/octet-stream` 或空时，
     * 用扩展名对应的标准 MIME 兜底，避免把表格存成二进制附件。
     */
    fun canonicalMime(extension: String, mime: String?): String? {
        val provided = mime?.trim()?.takeIf {
            it.isNotEmpty() && it != "application/octet-stream"
        }
        return provided ?: canonicalForExtension(extension)
    }
}
