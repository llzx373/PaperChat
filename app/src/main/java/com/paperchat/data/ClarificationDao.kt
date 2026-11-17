package com.paperchat.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ClarificationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ClarificationEntity)

    @Query("SELECT * FROM clarifications WHERE id = :id LIMIT 1")
    suspend fun get(id: String): ClarificationEntity?

    @Query(
        "SELECT * FROM clarifications WHERE conversationId = :conversationId " +
            "ORDER BY createdAt ASC, rowid ASC",
    )
    fun observeForConversation(conversationId: String): Flow<List<ClarificationEntity>>

    @Query(
        "SELECT * FROM clarifications WHERE conversationId = :conversationId " +
            "ORDER BY createdAt ASC, rowid ASC",
    )
    suspend fun getForConversation(conversationId: String): List<ClarificationEntity>

    @Query(
        "SELECT * FROM clarifications WHERE conversationId = :conversationId " +
            "AND status = 'AWAITING' ORDER BY createdAt DESC LIMIT 1",
    )
    suspend fun getPending(conversationId: String): ClarificationEntity?

    @Query(
        "UPDATE clarifications SET status = :status, updatedAt = :updatedAt " +
            "WHERE conversationId = :conversationId AND status = 'AWAITING' AND id != :keepId",
    )
    suspend fun dismissOtherPending(
        conversationId: String,
        keepId: String,
        status: String,
        updatedAt: Long,
    )

    @Query("SELECT * FROM clarifications WHERE messageId IN (:messageIds)")
    suspend fun getForMessages(messageIds: List<String>): List<ClarificationEntity>

    @Query(
        "UPDATE clarifications SET answersJson = :answersJson, answersText = :answersText, " +
            "status = :status, updatedAt = :updatedAt WHERE id = :id",
    )
    suspend fun updateAnswers(
        id: String,
        answersJson: String?,
        answersText: String?,
        status: String,
        updatedAt: Long,
    )

    @Query("UPDATE clarifications SET messageId = :messageId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun bindMessage(id: String, messageId: String, updatedAt: Long)

    @Query("DELETE FROM clarifications WHERE id = :id")
    suspend fun delete(id: String)

    @Query(
        "SELECT COUNT(*) FROM clarifications WHERE status = :status " +
            "AND createdAt >= :start AND createdAt < :end",
    )
    fun observeCountByStatus(status: String, start: Long, end: Long): Flow<Int>
}
