package com.paperchat.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ExcerptDao {
    @Query("SELECT * FROM excerpts ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ExcerptEntity>>

    @Query("SELECT COUNT(*) FROM excerpts")
    fun observeCount(): Flow<Int>

    /**
     * 列表用投影：`sourceValid` 由会话 / 消息是否仍存在决定。
     *
     * 查询同时引用 `conversations` 与 `messages`，Room 会把这两张表的写入也视为失效信号，
     * 因此另一入口删除会话后列表会自动把来源改成失效，不需要手动刷新按钮。
     */
    @Query(
        "SELECT e.*, " +
            "CASE WHEN e.conversationId IS NOT NULL AND e.messageId IS NOT NULL " +
            "AND EXISTS (SELECT 1 FROM conversations c WHERE c.id = e.conversationId) " +
            "AND EXISTS (SELECT 1 FROM messages m WHERE m.id = e.messageId) " +
            "THEN 1 ELSE 0 END AS sourceValid " +
            "FROM excerpts e ORDER BY e.createdAt DESC",
    )
    fun observeAllWithSource(): Flow<List<ExcerptWithSource>>

    @Query(
        "SELECT * FROM excerpts " +
            "WHERE text LIKE '%' || :query || '%' ESCAPE '\\' " +
            "OR IFNULL(note, '') LIKE '%' || :query || '%' ESCAPE '\\' " +
            "OR sourceTitle LIKE '%' || :query || '%' ESCAPE '\\' " +
            "ORDER BY createdAt DESC",
    )
    suspend fun search(query: String): List<ExcerptEntity>

    @Query(
        "SELECT e.*, " +
            "CASE WHEN e.conversationId IS NOT NULL AND e.messageId IS NOT NULL " +
            "AND EXISTS (SELECT 1 FROM conversations c WHERE c.id = e.conversationId) " +
            "AND EXISTS (SELECT 1 FROM messages m WHERE m.id = e.messageId) " +
            "THEN 1 ELSE 0 END AS sourceValid " +
            "FROM excerpts e " +
            "WHERE e.text LIKE '%' || :query || '%' ESCAPE '\\' " +
            "OR IFNULL(e.note, '') LIKE '%' || :query || '%' ESCAPE '\\' " +
            "OR e.sourceTitle LIKE '%' || :query || '%' ESCAPE '\\' " +
            "ORDER BY e.createdAt DESC",
    )
    suspend fun searchWithSource(query: String): List<ExcerptWithSource>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(excerpt: ExcerptEntity)

    @Query("UPDATE excerpts SET note = :note, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateNote(id: String, note: String?, updatedAt: Long)

    @Query("DELETE FROM excerpts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM excerpts")
    suspend fun deleteAll()

    @Query("SELECT * FROM excerpts ORDER BY createdAt DESC")
    suspend fun getAll(): List<ExcerptEntity>

    @Query(
        "SELECT e.*, " +
            "CASE WHEN e.conversationId IS NOT NULL AND e.messageId IS NOT NULL " +
            "AND EXISTS (SELECT 1 FROM conversations c WHERE c.id = e.conversationId) " +
            "AND EXISTS (SELECT 1 FROM messages m WHERE m.id = e.messageId) " +
            "THEN 1 ELSE 0 END AS sourceValid " +
            "FROM excerpts e ORDER BY e.createdAt DESC",
    )
    suspend fun getAllWithSource(): List<ExcerptWithSource>

    @Query("SELECT COUNT(*) FROM excerpts")
    suspend fun count(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM excerpts WHERE dedupeKey = :key)")
    suspend fun existsByDedupeKey(key: String): Boolean
}
