package com.paperchat.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "context_capsules",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["startMessageId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["anchorMessageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId"), Index("startMessageId"), Index("anchorMessageId")],
)
data class ContextCapsuleEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val startMessageId: String,
    val anchorMessageId: String,
    val summary: String,
    val sourceMessageCount: Int,
    val providerId: String? = null,
    val modelId: String? = null,
    val promptVersion: Int = 1,
    val createdAt: Long,
)
