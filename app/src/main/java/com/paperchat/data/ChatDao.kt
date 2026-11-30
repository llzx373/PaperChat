package com.paperchat.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.paperchat.data.history.HistorySearchRow
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM conversations WHERE archived = 0 ORDER BY pinned DESC, updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE archived = 1 ORDER BY pinned DESC, updatedAt DESC")
    fun observeArchivedConversations(): Flow<List<ConversationEntity>>

    @Query("UPDATE conversations SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean)

    @Query(
        "SELECT DISTINCT c.*, COALESCE(" +
            "(" +
            "SELECT substr(" +
            "replace(replace(msg.content, char(10), ' '), char(13), ' '), " +
            "max(1, instr(msg.content, :rawQuery) - 12), 60" +
            ") " +
            "FROM messages msg " +
            "WHERE msg.conversationId = c.id " +
            "AND msg.content LIKE '%' || :query || '%' ESCAPE '\\' " +
            "ORDER BY msg.createdAt ASC, msg.rowid ASC LIMIT 1" +
            "), " +
            "(" +
            "SELECT '澄清 · ' || substr(" +
            "replace(replace(cl.answersText, char(10), ' '), char(13), ' '), " +
            "max(1, instr(cl.answersText, :rawQuery) - 12), 60" +
            ") " +
            "FROM clarifications cl " +
            "WHERE cl.conversationId = c.id AND cl.status = 'ANSWERED' " +
            "AND cl.answersText LIKE '%' || :query || '%' ESCAPE '\\' " +
            "ORDER BY cl.createdAt ASC, cl.rowid ASC LIMIT 1" +
            ")" +
            ") AS snippet " +
            "FROM conversations c " +
            "LEFT JOIN messages m ON m.conversationId = c.id " +
            "WHERE c.title LIKE '%' || :query || '%' ESCAPE '\\' " +
            "OR IFNULL(c.preview, '') LIKE '%' || :query || '%' ESCAPE '\\' " +
            "OR m.content LIKE '%' || :query || '%' ESCAPE '\\' " +
            "OR EXISTS (" +
            "SELECT 1 FROM clarifications cl " +
            "WHERE cl.conversationId = c.id AND cl.status = 'ANSWERED' " +
            "AND cl.answersText LIKE '%' || :query || '%' ESCAPE '\\'" +
            ") " +
            "ORDER BY c.pinned DESC, c.updatedAt DESC LIMIT 100",
    )
    fun searchConversations(query: String, rawQuery: String): Flow<List<ConversationSearchHit>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, rowid ASC")
    fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, rowid ASC")
    suspend fun getMessages(conversationId: String): List<MessageEntity>

    /**
     * 分支拓扑投影：算分支索引、兄弟与叶子只需要父子关系，别把整会话正文（单条最长 4 万字）读进堆。
     *
     * 顺序必须保持 `createdAt ASC, rowid ASC`：兄弟顺序、上一个 / 下一个的指向和「沿最后一个子节点
     * 走到叶」的叶子选择都依赖它与 [getMessages] 一致。
     */
    @Query(
        "SELECT id, parentId FROM messages WHERE conversationId = :conversationId " +
            "ORDER BY createdAt ASC, rowid ASC",
    )
    suspend fun getMessageLinks(conversationId: String): List<MessageLink>

    @Query(
        "WITH RECURSIVE active_path(id, parentId, depth) AS (" +
            "SELECT id, parentId, 0 FROM messages WHERE id = (" +
            "SELECT activeLeafMessageId FROM conversations WHERE id = :conversationId" +
            ") " +
            "UNION ALL " +
            "SELECT parent.id, parent.parentId, active_path.depth + 1 FROM messages AS parent " +
            "JOIN active_path ON parent.id = active_path.parentId" +
            ") " +
            "SELECT messages.* FROM messages JOIN active_path ON messages.id = active_path.id " +
            "ORDER BY active_path.depth DESC",
    )
    fun observeActiveMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query(
        "WITH RECURSIVE active_path(id, parentId, depth) AS (" +
            "SELECT id, parentId, 0 FROM messages WHERE id = (" +
            "SELECT activeLeafMessageId FROM conversations WHERE id = :conversationId" +
            ") " +
            "UNION ALL " +
            "SELECT parent.id, parent.parentId, active_path.depth + 1 FROM messages AS parent " +
            "JOIN active_path ON parent.id = active_path.parentId" +
            "), recent_path AS (" +
            "SELECT id, depth FROM active_path ORDER BY depth ASC LIMIT :limit" +
            ") " +
            "SELECT messages.* FROM messages JOIN recent_path ON messages.id = recent_path.id " +
            "ORDER BY recent_path.depth DESC",
    )
    fun observeRecentActiveMessages(conversationId: String, limit: Int): Flow<List<MessageEntity>>

    @Query(
        "WITH RECURSIVE active_path(id, parentId, depth) AS (" +
            "SELECT id, parentId, 0 FROM messages WHERE id = (" +
            "SELECT activeLeafMessageId FROM conversations WHERE id = :conversationId" +
            ") " +
            "UNION ALL " +
            "SELECT parent.id, parent.parentId, active_path.depth + 1 FROM messages AS parent " +
            "JOIN active_path ON parent.id = active_path.parentId" +
            ") SELECT COUNT(*) FROM active_path",
    )
    fun observeActiveMessageCount(conversationId: String): Flow<Int>

    /**
     * R-14：目标消息在活动分支上的深度（叶消息为 0，向前递加）；不在活动分支时返回 null。
     *
     * 历史来源跳转要先按这个深度扩窗，否则 30 条窗口外的旧消息会被当成「不在当前分支」。
     */
    @Query(
        "WITH RECURSIVE active_path(id, parentId, depth) AS (" +
            "SELECT id, parentId, 0 FROM messages WHERE id = (" +
            "SELECT activeLeafMessageId FROM conversations WHERE id = :conversationId" +
            ") " +
            "UNION ALL " +
            "SELECT parent.id, parent.parentId, active_path.depth + 1 FROM messages AS parent " +
            "JOIN active_path ON parent.id = active_path.parentId" +
            ") SELECT depth FROM active_path WHERE id = :messageId",
    )
    suspend fun getActiveMessageDepth(conversationId: String, messageId: String): Int?

    @Query(
        "WITH RECURSIVE active_path(id, parentId, depth) AS (" +
            "SELECT id, parentId, 0 FROM messages WHERE id = (" +
            "SELECT activeLeafMessageId FROM conversations WHERE id = :conversationId" +
            ") " +
            "UNION ALL " +
            "SELECT parent.id, parent.parentId, active_path.depth + 1 FROM messages AS parent " +
            "JOIN active_path ON parent.id = active_path.parentId" +
            ") " +
            "SELECT messages.* FROM messages JOIN active_path ON messages.id = active_path.id " +
            "ORDER BY active_path.depth DESC",
    )
    suspend fun getActiveMessages(conversationId: String): List<MessageEntity>

    /**
     * 预览锚点：活动分支上「最深的、正文非空白或带附件」的消息，只取 id 与正文。
     *
     * 等价于原来把整条活动分支读出来后取最后一条满足条件的消息，但只回一行、一个字段；
     * 附件只用 EXISTS 判断有无，命中后再按 id 取一次明细。
     *
     * `trim(content, char(...))` 用来在 SQL 里复刻 `String.isNotBlank()`：码点取自 Kotlin
     * `Char.isWhitespace()`（JVM 上是 `Character.isWhitespace || Character.isSpaceChar`）。
     * 少了这一步，只剩换行 / 空格 / 全角空格的流式占位消息会被当成「有内容」，预览就变了。
     */
    @Query(
        "WITH RECURSIVE active_path(id, parentId, depth) AS (" +
            "SELECT id, parentId, 0 FROM messages WHERE id = (" +
            "SELECT activeLeafMessageId FROM conversations WHERE id = :conversationId" +
            ") " +
            "UNION ALL " +
            "SELECT parent.id, parent.parentId, active_path.depth + 1 FROM messages AS parent " +
            "JOIN active_path ON parent.id = active_path.parentId" +
            ") " +
            "SELECT messages.id AS id, messages.content AS content FROM messages " +
            "JOIN active_path ON messages.id = active_path.id " +
            "WHERE trim(messages.content, char(9, 10, 11, 12, 13, 28, 29, 30, 31, 32, 160, 5760, " +
            "8192, 8193, 8194, 8195, 8196, 8197, 8198, 8199, 8200, 8201, 8202, 8232, 8233, 8239, " +
            "8287, 12288)) != '' " +
            "OR EXISTS (SELECT 1 FROM attachments a WHERE a.messageId = messages.id) " +
            "ORDER BY active_path.depth ASC LIMIT 1",
    )
    suspend fun getActivePreviewMessage(conversationId: String): PreviewMessage?

    @Query(
        "SELECT conversationId, messageId FROM (" +
            "SELECT conversationId, id AS messageId, createdAt, rowid AS sortRowid " +
            "FROM messages WHERE content LIKE '%' || :query || '%' ESCAPE '\\' " +
            "UNION ALL " +
            "SELECT cl.conversationId, cl.messageId, cl.createdAt, cl.rowid AS sortRowid " +
            "FROM clarifications cl WHERE cl.messageId IS NOT NULL " +
            "AND cl.status = 'ANSWERED' " +
            "AND cl.answersText LIKE '%' || :query || '%' ESCAPE '\\'" +
            ") ORDER BY conversationId ASC, createdAt ASC, sortRowid ASC LIMIT 200",
    )
    suspend fun findBranchTargets(query: String): List<ConversationBranchTarget>

    /**
     * R-14：历史检索。排除归档会话、当前会话与空消息，只匹配消息正文；包含所有分支的消息
     * （点击来源时再激活分支）。[escapedQuery] 必须由 `HistorySearch.escapeLike` 处理过，
     * 否则用户输入里的 `%` / `_` / `\` 会被当成通配符。
     */
    @Query(
        "SELECT m.id AS messageId, m.conversationId AS conversationId, m.role AS role, " +
            "m.content AS content, m.createdAt AS createdAt, c.title AS conversationTitle " +
            "FROM messages m " +
            "JOIN conversations c ON c.id = m.conversationId " +
            "WHERE c.archived = 0 " +
            "AND m.conversationId != :currentConversationId " +
            "AND m.content LIKE '%' || :escapedQuery || '%' ESCAPE '\\' " +
            "AND m.content != '' " +
            "AND m.status != 'streaming' " +
            "ORDER BY m.createdAt DESC " +
            "LIMIT :limit",
    )
    suspend fun searchHistoryMessages(
        currentConversationId: String,
        escapedQuery: String,
        limit: Int,
    ): List<HistorySearchRow>

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun getMessage(id: String): MessageEntity?

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestConversation(): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getConversation(id: String): ConversationEntity?

    @Query("UPDATE conversations SET providerId = :providerId, modelId = :modelId WHERE id = :id")
    suspend fun updateConversationModel(id: String, providerId: String, modelId: String)

    @Query("UPDATE conversations SET searchMode = :mode WHERE id = :id")
    suspend fun updateSearchMode(id: String, mode: String)

    @Query("UPDATE conversations SET expertId = :expertId WHERE id = :id")
    suspend fun updateConversationExpert(id: String, expertId: String?)

    @Query("UPDATE conversations SET expertId = NULL WHERE expertId = :expertId")
    suspend fun clearExpertFromConversations(expertId: String)

    @Query(
        "SELECT c.* FROM citations c INNER JOIN messages m ON c.messageId = m.id " +
            "WHERE m.conversationId = :conversationId ORDER BY c.idx ASC",
    )
    fun observeCitations(conversationId: String): Flow<List<CitationEntity>>

    @Query("DELETE FROM citations WHERE messageId = :messageId")
    suspend fun deleteCitations(messageId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCitations(citations: List<CitationEntity>)

    @Query(
        "SELECT a.id, a.messageId, a.kind, a.fileName, a.mimeType, a.sizeBytes, " +
            "a.localPath, a.sendPath, a.width, a.height, NULL AS extractedText, " +
            "a.textTruncated, a.sortOrder, a.createdAt FROM attachments a " +
            "INNER JOIN messages m ON a.messageId = m.id " +
            "WHERE m.conversationId = :conversationId ORDER BY a.sortOrder ASC",
    )
    fun observeAttachments(conversationId: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE id = :id LIMIT 1")
    suspend fun getAttachment(id: String): AttachmentEntity?

    @Query(
        "SELECT a.* FROM attachments a INNER JOIN messages m ON a.messageId = m.id " +
            "WHERE m.conversationId = :conversationId ORDER BY a.sortOrder ASC",
    )
    suspend fun getAttachmentsForConversation(conversationId: String): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE messageId = :messageId ORDER BY sortOrder ASC")
    suspend fun getAttachments(messageId: String): List<AttachmentEntity>

    @Query("SELECT * FROM attachments WHERE messageId IN (:messageIds)")
    suspend fun getAttachmentsForMessages(messageIds: List<String>): List<AttachmentEntity>

    @Query("SELECT * FROM attachments")
    suspend fun getAllAttachments(): List<AttachmentEntity>

    /** 冷启动孤儿清理只需要路径；不要为了拿路径把最长 4 万字的 extractedText 读进堆。 */
    @Query(
        "SELECT localPath FROM attachments " +
            "UNION SELECT sendPath FROM attachments WHERE sendPath IS NOT NULL",
    )
    suspend fun getAllAttachmentPaths(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttachments(attachments: List<AttachmentEntity>)

    @Query("DELETE FROM attachments WHERE messageId = :messageId")
    suspend fun deleteAttachments(messageId: String)

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun deleteAttachment(id: String)

    @Query("UPDATE messages SET status = :status WHERE status = 'streaming'")
    suspend fun updateStreamingStatus(status: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Query(
        "UPDATE messages SET content = :content, reasoning = :reasoning, " +
            "status = :status, error = :error WHERE id = :id",
    )
    suspend fun updateAssistantContent(
        id: String,
        content: String,
        reasoning: String,
        status: String,
        error: String?,
    )

    @Query("SELECT conversationId FROM messages WHERE id = :id LIMIT 1")
    suspend fun getConversationIdForMessage(id: String): String?

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameConversation(id: String, title: String, updatedAt: Long)

    @Query("UPDATE conversations SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touchConversation(id: String, updatedAt: Long)

    @Query("UPDATE conversations SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("UPDATE conversations SET preview = :preview, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updatePreview(id: String, preview: String?, updatedAt: Long)

    @Query("UPDATE conversations SET activeLeafMessageId = :messageId WHERE id = :conversationId")
    suspend fun updateActiveLeaf(conversationId: String, messageId: String?)

    @Query("UPDATE conversations SET generationOverridesJson = :overridesJson WHERE id = :conversationId")
    suspend fun updateGenerationOverrides(conversationId: String, overridesJson: String?)

    @Query(
        "SELECT c.* FROM citations c INNER JOIN messages m ON c.messageId = m.id " +
            "WHERE m.conversationId = :conversationId ORDER BY c.idx ASC",
    )
    suspend fun getCitations(conversationId: String): List<CitationEntity>

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: String)

    @Query("DELETE FROM messages WHERE id IN (:ids)")
    suspend fun deleteMessages(ids: List<String>)

    @Query("UPDATE messages SET content = :content WHERE id = :id")
    suspend fun updateMessageContent(id: String, content: String)

    @Query("UPDATE messages SET status = :status WHERE id = :id")
    suspend fun updateMessageStatus(id: String, status: String)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("DELETE FROM conversations")
    suspend fun deleteAllConversations()
}
