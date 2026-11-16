package com.paperchat.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "clarifications",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId"), Index("messageId")],
)
data class ClarificationEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val messageId: String? = null,
    val sourceText: String,
    val reason: String? = null,
    val questionsJson: String,
    val answersJson: String? = null,
    val answersText: String? = null,
    val status: String,
    val providerId: String? = null,
    val modelId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
