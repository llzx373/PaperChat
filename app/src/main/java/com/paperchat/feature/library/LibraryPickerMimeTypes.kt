package com.paperchat.feature.library

import com.paperchat.data.attachments.AttachmentMimeTypes

/**
 * R-06：资料架导入选择器的 MIME 过滤列表。
 *
 * 只收可提取文本的七种格式；图片、音频、视频不在资料架范围内。与
 * [com.paperchat.data.library.LibraryRules.SUPPORTED_FORMATS] 同步。
 */
object LibraryPickerMimeTypes {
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
    )
}
