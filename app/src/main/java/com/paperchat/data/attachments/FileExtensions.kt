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

    /**
     * 目录名 / 文件名里使用的 ID 只允许单段安全字符。
     *
     * 附件按 `attachments/<conversationId>/`、资料按 `library/<id>.<ext>` 落盘；
     * 这些 ID 可能来自 `.paperchat`，必须在进入 File 之前拒绝分隔符与 `..`。
     */
    fun requireSafePathSegment(id: String) {
        require(
            id.isNotBlank() &&
                id.length <= 128 &&
                id != "." &&
                id != ".." &&
                id.none { it == '/' || it == '\\' || it == ':' || it.isISOControl() },
        ) { "非法的文件路径 ID" }
    }
}
