package com.paperchat.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * 一条摘抄。来源会话 / 消息只保存 ID 快照，不设外键：删除会话后摘抄仍要留下，
 * 由 [ExcerptRules] 的快照字段继续显示标题，读取时再判断来源是否仍然有效。
 */
@Serializable
@Entity(
    tableName = "excerpts",
    indices = [
        Index("createdAt"),
        Index("conversationId"),
        Index("messageId"),
        Index(value = ["dedupeKey"], unique = true),
    ],
)
data class ExcerptEntity(
    @PrimaryKey val id: String,
    val text: String,
    val note: String? = null,
    val dedupeKey: String,
    val conversationId: String? = null,
    val messageId: String? = null,
    val sourceTitle: String,
    val sourceRole: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/** 摘抄 + 来源是否仍然存在（会话与消息都还在才可跳转）。 */
data class ExcerptWithSource(
    @Embedded val excerpt: ExcerptEntity,
    val sourceValid: Boolean,
)
