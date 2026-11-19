package com.paperchat.data.attachments

/**
 * R-06：从 SAF URI 读取元数据的小工具。
 *
 * 资料架导入与聊天附件导入都需要「文件名 + 大小」，抽出来避免两套实现漂移：
 * 资料架按文件名识别格式，附件按 MIME 分支，任一处漏读都会导致格式判断不同。
 */
internal object UriMetadata {
    fun fileName(resolver: android.content.ContentResolver, uri: android.net.Uri): String? {
        val queried = runCatching {
            resolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.takeIf { it.isNotBlank() } else null
            }
        }.getOrNull()
        // 部分提供方（含 file:// 测试路径）没有 DISPLAY_NAME 行，退回 URI 末段，
        // 否则 .csv / .xlsx / .pptx 会丢掉扩展名、无法按扩展名兜底识别。
        return queried ?: uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
    }

    fun size(resolver: android.content.ContentResolver, uri: android.net.Uri): Long? = runCatching {
        resolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
            if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else null
        }
    }.getOrNull()
}
