package com.paperchat.data.library

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 资料架里的一份文档（R-06）。
 *
 * 独立于会话与消息：不设外键，删除会话 / 清空全部会话都不影响资料架；删除资料也不影响
 * 已发送消息里的附件（挂载时复制到会话附件目录，二者互不引用）。
 *
 * `storedPath` 是本机绝对路径，**不进入备份 JSON**；备份使用
 * `BackupLibraryDocument.entry`（`library/<id>/original.<ext>`），恢复时重新生成本地路径。
 * `extractedText` 最多 40,000 字，导入时已截断，`textTruncated` 记录是否被截断。
 */
@Entity(
    tableName = "library_documents",
    indices = [
        Index(value = ["contentHash"], unique = true),
        Index(value = ["lastUsedAt"]),
        Index(value = ["displayName"]),
        Index(value = ["sourceUrl"]),
    ],
)
data class LibraryDocumentEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val fileName: String,
    val mimeType: String,
    val format: String,
    val sizeBytes: Long,
    val contentHash: String,
    val storedPath: String,
    val extractedText: String,
    @ColumnInfo(defaultValue = "0") val textTruncated: Boolean = false,
    val pageCount: Int? = null,
    val createdAt: Long,
    val lastUsedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val useCount: Int = 0,
    /** R-15B：网页来源的规范化 URL；本地文件导入的资料为 null。 */
    val sourceUrl: String? = null,
)
