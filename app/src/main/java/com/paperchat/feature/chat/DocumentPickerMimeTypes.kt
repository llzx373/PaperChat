package com.paperchat.feature.chat

import com.paperchat.data.attachments.AttachmentMimeTypes

/**
 * R-10：文档选择器的 MIME 过滤列表。
 *
 * 单独抽成对象是为了让过滤列表与 [com.paperchat.data.attachments.AttachmentProcessor]
 * 的解析分支一起被测试覆盖——两边不同步时，文件会被选中却导入失败。
 */
object DocumentPickerMimeTypes {
    val values: Array<String> = arrayOf(
        AttachmentMimeTypes.PDF,
        AttachmentMimeTypes.DOCX,
        "text/plain",
        "text/markdown",
        AttachmentMimeTypes.CSV,
        AttachmentMimeTypes.CSV_ALTERNATE,
        AttachmentMimeTypes.CSV_APPLICATION,
        AttachmentMimeTypes.XLSX,
        AttachmentMimeTypes.PPTX,
        "image/*",
    )
}
