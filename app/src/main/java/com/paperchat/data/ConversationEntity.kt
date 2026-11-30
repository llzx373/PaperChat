package com.paperchat.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "AUTO") val searchMode: String = SearchMode.AUTO,
    val providerId: String? = null,
    val modelId: String? = null,
    val expertId: String? = null,
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
    val preview: String? = null,
    val activeLeafMessageId: String? = null,
    val generationOverridesJson: String? = null,
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
)

object SearchMode {
    const val AUTO = "AUTO"
    const val OFF = "OFF"

    fun isOn(mode: String): Boolean = mode != OFF

    fun next(mode: String): String = if (isOn(mode)) OFF else AUTO

    fun normalize(mode: String): String = if (mode == OFF) OFF else AUTO
}

@Serializable
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId"), Index("parentId")],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val reasoning: String = "",
    val status: String = "completed",
    val createdAt: Long,
    val error: String? = null,
    val parentId: String? = null,
)

object MessageRole {
    const val USER = "user"
    const val ASSISTANT = "assistant"
}

object MessageStatus {
    const val STREAMING = "streaming"
    const val COMPLETED = "completed"
    const val STOPPED = "stopped"
    const val FAILED = "failed"
}

data class MessageBranchInfo(
    val index: Int,
    val count: Int,
    val previousId: String?,
    val nextId: String?,
)

data class ConversationBranchTarget(
    val conversationId: String,
    val messageId: String,
)

/** 分支拓扑投影：只带 id 与 parentId，算分支索引 / 兄弟 / 叶子时不需要正文。 */
data class MessageLink(
    val id: String,
    val parentId: String?,
)

/** 预览锚点投影：只带 id 与正文，附件由调用方按 id 再查一次。 */
data class PreviewMessage(
    val id: String,
    val content: String,
)

data class ConversationSearchHit(
    @Embedded val conversation: ConversationEntity,
    val snippet: String?,
)
