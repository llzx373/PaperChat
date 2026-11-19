package com.paperchat.data.attachments

/**
 * 扩展名清洗的单一实现（R-06 从 `AttachmentStore.newFile` 抽出）。
 *
 * 附件与资料架都按「UUID + 扩展名」落盘：≤ 12 位字母数字，失败回退 `bin`。
 * 不过滤会让 `../`、路径分隔符或超长尾巴进入文件名。
 */
object FileExtensions {
    fun sanitize(extension: String): String {
        val cleaned = extension.trim()
            .trimStart('.')
            .filter { it.isLetterOrDigit() }
            .take(12)
        return cleaned.ifBlank { "bin" }.lowercase()
    }
}
