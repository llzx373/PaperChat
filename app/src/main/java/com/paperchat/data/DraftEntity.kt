package com.paperchat.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.paperchat.data.attachments.DraftAttachment

/**
 * 会话草稿文本（R-04）。
 *
 * 每个会话最多一行；`conversationId` 既是主键也是外键，删除会话时随
 * [ConversationEntity] 级联删除。文本超过 `DraftRules.MAX_TEXT_CHARS` 时只保存前
 * 20 万个字符：内存保留全文，落库截断，避免输入框里粘贴大段文本把数据库撑大。
 */
@Entity(
    tableName = "drafts",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DraftEntity(
    @PrimaryKey val conversationId: String,
    @ColumnInfo(defaultValue = "''") val text: String = "",
    val updatedAt: Long,
)

/**
 * 草稿附件（R-04）。
 *
 * 与 [AttachmentEntity] 字段一致，但没有 `messageId`：草稿附件不属于任何消息。
 * 文件仍放在 `filesDir/attachments/<conversationId>/`，发送成功后记录被删除、文件
 * 由消息附件接管同一路径，所以**删记录不删文件**。
 */
@Entity(
    tableName = "draft_attachments",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class DraftAttachmentEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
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

/** 草稿文本落库上限；内存里的输入不截断。 */
const val DRAFT_MAX_TEXT_CHARS = 200_000

fun DraftAttachmentEntity.toDraftAttachment(): DraftAttachment = DraftAttachment(
    id = id,
    kind = kind,
    fileName = fileName,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    localPath = localPath,
    sendPath = sendPath,
    width = width,
    height = height,
    extractedText = extractedText,
    textTruncated = textTruncated,
    sortOrder = sortOrder,
)

fun DraftAttachment.toEntity(conversationId: String, createdAt: Long): DraftAttachmentEntity =
    DraftAttachmentEntity(
        id = id,
        conversationId = conversationId,
        kind = kind,
        fileName = fileName,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        localPath = localPath,
        sendPath = sendPath,
        width = width,
        height = height,
        extractedText = extractedText,
        textTruncated = textTruncated,
        sortOrder = sortOrder,
        createdAt = createdAt,
    )
