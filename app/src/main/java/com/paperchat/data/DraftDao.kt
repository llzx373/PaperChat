package com.paperchat.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * 草稿读写（R-04）。
 *
 * 写操作都在 IO 线程调用（`ChatViewModel` 统一 `withContext(Dispatchers.IO)`）；
 * 附件记录即时写入，文本按 500ms 防抖写入。
 */
@Dao
interface DraftDao {
    @Query("SELECT * FROM drafts WHERE conversationId = :conversationId LIMIT 1")
    suspend fun getDraft(conversationId: String): DraftEntity?

    @Query("SELECT * FROM drafts WHERE conversationId = :conversationId LIMIT 1")
    fun observeDraft(conversationId: String): Flow<DraftEntity?>

    @Query(
        """
        INSERT INTO drafts (conversationId, text, updatedAt)
        VALUES (:conversationId, :text, :updatedAt)
        ON CONFLICT(conversationId) DO UPDATE SET
            text = excluded.text,
            updatedAt = excluded.updatedAt
        """,
    )
    suspend fun upsertText(conversationId: String, text: String, updatedAt: Long)

    @Query("DELETE FROM drafts WHERE conversationId = :conversationId")
    suspend fun deleteDraftText(conversationId: String)

    @Query("SELECT * FROM draft_attachments WHERE conversationId = :conversationId ORDER BY sortOrder ASC")
    suspend fun getAttachments(conversationId: String): List<DraftAttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttachment(attachment: DraftAttachmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttachments(attachments: List<DraftAttachmentEntity>)

    @Query("DELETE FROM draft_attachments WHERE id = :id")
    suspend fun deleteAttachment(id: String)

    @Query("DELETE FROM draft_attachments WHERE conversationId = :conversationId")
    suspend fun deleteAllAttachments(conversationId: String)

    /** 整表替换必须在同一事务里完成，避免进程死在“已删未插”之间丢掉全部草稿附件。 */
    @Transaction
    suspend fun replaceAttachments(
        conversationId: String,
        attachments: List<DraftAttachmentEntity>,
    ) {
        deleteAllAttachments(conversationId)
        if (attachments.isNotEmpty()) insertAttachments(attachments)
    }

    /** 文本 + 附件记录一起删除；文件由调用方决定是否删除（发送成功时不删文件）。 */
    @Transaction
    suspend fun deleteDraft(conversationId: String) {
        deleteDraftText(conversationId)
        deleteAllAttachments(conversationId)
    }

    /** 全部草稿附件的 `localPath` 与 `sendPath`，供启动时的孤儿清理使用。 */
    @Query(
        """
        SELECT localPath FROM draft_attachments
        UNION
        SELECT sendPath FROM draft_attachments WHERE sendPath IS NOT NULL
        """,
    )
    suspend fun getAllAttachmentPaths(): List<String>

    @Query("SELECT * FROM draft_attachments")
    suspend fun getAllAttachments(): List<DraftAttachmentEntity>

    @Query("DELETE FROM drafts")
    suspend fun deleteAllDraftText()

    @Query("DELETE FROM draft_attachments")
    suspend fun deleteAllDraftAttachments()

    /** REPLACE 恢复备份后清空本地草稿（草稿不进入 `.paperchat`）。 */
    @Transaction
    suspend fun clearAll() {
        deleteAllDraftText()
        deleteAllDraftAttachments()
    }
}
