package com.paperchat.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "citations",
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
data class CitationEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val idx: Int,
    val title: String,
    val url: String,
    val domain: String?,
    val snippet: String?,
    val provider: String,
    val kind: String = CitationKind.WEB,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val address: String? = null,
    val distanceMeters: Int? = null,
    val routeJson: String? = null,
    /** R-14：历史来源指向的会话；会话删除后保留快照标题，这里可能已不存在。 */
    val sourceConversationId: String? = null,
    /** R-14：历史来源指向的消息；消息删除后仍保留该行，点击时提示「原消息已删除」。 */
    val sourceMessageId: String? = null,
) {
    val isPlace: Boolean
        get() = kind == CitationKind.PLACE

    val isRoute: Boolean
        get() = kind == CitationKind.ROUTE

    /** R-14：历史会话来源。不显示域名、外链，点击走会话跳转。 */
    val isHistory: Boolean
        get() = kind == CitationKind.HISTORY
}

object CitationKind {
    const val WEB = "web"
    const val PLACE = "place"
    const val ROUTE = "route"
    const val HISTORY = "history"

    /** 除历史来源外的来源共用 [CitationEntity.idx] 的 1..n 编号。 */
    fun isWebFamily(kind: String): Boolean = kind != HISTORY
}
