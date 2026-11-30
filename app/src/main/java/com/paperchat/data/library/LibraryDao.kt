package com.paperchat.data.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * 资料架读写（R-06）。
 *
 * 列表排序：最近挂载优先（`lastUsedAt` 倒序），从未挂载过的按 `createdAt` 倒序排在
 * 已挂载资料之后仍保持稳定（用 `COALESCE` 合成同一个时间轴）。搜索只匹配
 * `displayName` / `fileName`，不搜索正文。
 */
@Dao
interface LibraryDao {
    /**
     * 列表投影：extractedText 最大 4 万字/条，资料架满时全部加载会占用几十 MB。
     * 列表只需要元数据，预览时再按 id 取全文。
     */
    @Query(
        """
        SELECT id, displayName, fileName, mimeType, format, sizeBytes, contentHash, storedPath,
            '' AS extractedText, textTruncated, pageCount, createdAt, lastUsedAt, useCount, sourceUrl
        FROM library_documents
        ORDER BY COALESCE(lastUsedAt, createdAt) DESC, createdAt DESC
        """,
    )
    fun observeAll(): Flow<List<LibraryDocumentEntity>>

    @Query("SELECT COUNT(*) FROM library_documents")
    fun observeCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM library_documents")
    fun observeTotalBytes(): Flow<Long>

    @Query(
        """
        SELECT id, displayName, fileName, mimeType, format, sizeBytes, contentHash, storedPath,
            '' AS extractedText, textTruncated, pageCount, createdAt, lastUsedAt, useCount, sourceUrl
        FROM library_documents
        WHERE displayName LIKE :pattern ESCAPE '\'
           OR fileName LIKE :pattern ESCAPE '\'
           OR sourceUrl LIKE :pattern ESCAPE '\'
        ORDER BY COALESCE(lastUsedAt, createdAt) DESC, createdAt DESC
        """,
    )
    fun searchByName(pattern: String): Flow<List<LibraryDocumentEntity>>

    @Query("SELECT * FROM library_documents WHERE id = :id LIMIT 1")
    suspend fun get(id: String): LibraryDocumentEntity?

    @Query("SELECT * FROM library_documents WHERE contentHash = :contentHash LIMIT 1")
    suspend fun getByHash(contentHash: String): LibraryDocumentEntity?

    @Query("SELECT * FROM library_documents WHERE sourceUrl = :sourceUrl LIMIT 1")
    suspend fun getBySourceUrl(sourceUrl: String): LibraryDocumentEntity?

    /** 唯一哈希索引兜底并发导入：冲突时抛异常，由调用方按「已存在」处理。 */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(document: LibraryDocumentEntity)

    @Query("UPDATE library_documents SET displayName = :displayName WHERE id = :id")
    suspend fun rename(id: String, displayName: String)

    @Query("UPDATE library_documents SET lastUsedAt = :usedAt, useCount = useCount + 1 WHERE id = :id")
    suspend fun markUsed(id: String, usedAt: Long)

    @Query("DELETE FROM library_documents WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM library_documents")
    suspend fun getAll(): List<LibraryDocumentEntity>

    /** 孤儿清理只需要路径；避免把每份资料的完整正文读进内存。 */
    @Query("SELECT storedPath FROM library_documents")
    suspend fun getAllStoredPaths(): List<String>

    @Query("SELECT COUNT(*) FROM library_documents")
    suspend fun count(): Int

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM library_documents")
    suspend fun totalBytes(): Long

    @Query("DELETE FROM library_documents")
    suspend fun deleteAll()
}
