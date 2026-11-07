package com.paperchat.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("messageId")],
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val kind: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localPath: String,
    val sendPath: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val extractedText: String? = null,
    val textTruncated: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long,
)

object AttachmentKind {
    const val IMAGE = "image"
    const val DOCUMENT = "document"

    fun isImage(kind: String): Boolean = kind == IMAGE
}
