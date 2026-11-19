package com.paperchat.data.backup

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.CitationEntity
import com.paperchat.data.ContextCapsuleEntity
import com.paperchat.data.ConversationEntity
import com.paperchat.data.ExpertEntity
import com.paperchat.data.MessageEntity
import com.paperchat.data.ModelEntity
import com.paperchat.data.ProviderEntity

@Dao
interface BackupDao {
    @Query("SELECT * FROM conversations")
    suspend fun getConversations(): List<ConversationEntity>

    @Query("SELECT * FROM messages")
    suspend fun getMessages(): List<MessageEntity>

    @Query("SELECT * FROM citations")
    suspend fun getCitations(): List<CitationEntity>

    @Query("SELECT * FROM attachments")
    suspend fun getAttachments(): List<AttachmentEntity>

    @Query("SELECT * FROM providers")
    suspend fun getProviders(): List<ProviderEntity>

    @Query("SELECT * FROM models")
    suspend fun getModels(): List<ModelEntity>

    @Query("SELECT * FROM experts")
    suspend fun getExperts(): List<ExpertEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertConversations(items: List<ConversationEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMessages(items: List<MessageEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCitations(items: List<CitationEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAttachments(items: List<AttachmentEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertProviders(items: List<ProviderEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertModels(items: List<ModelEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExperts(items: List<ExpertEntity>)

    @Query("SELECT * FROM context_capsules")
    suspend fun getContextCapsules(): List<ContextCapsuleEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertContextCapsules(items: List<ContextCapsuleEntity>)

    @Query("SELECT * FROM clarifications")
    suspend fun getClarifications(): List<com.paperchat.data.ClarificationEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertClarifications(items: List<com.paperchat.data.ClarificationEntity>)

    @Query("SELECT * FROM usage_records")
    suspend fun getUsageRecords(): List<com.paperchat.data.usage.UsageRecordEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUsageRecords(items: List<com.paperchat.data.usage.UsageRecordEntity>)

    @Query("DELETE FROM usage_records")
    suspend fun deleteAllUsageRecords()

    @Query("SELECT * FROM excerpts")
    suspend fun getExcerpts(): List<com.paperchat.data.ExcerptEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExcerpts(items: List<com.paperchat.data.ExcerptEntity>)

    @Query("DELETE FROM excerpts")
    suspend fun deleteAllExcerpts()

    // R-06：资料架。资料独立于会话，删除会话不影响资料；REPLACE 恢复时整表清空。
    @Query("SELECT * FROM library_documents")
    suspend fun getLibraryDocuments(): List<com.paperchat.data.library.LibraryDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLibraryDocuments(
        items: List<com.paperchat.data.library.LibraryDocumentEntity>,
    )

    @Query("DELETE FROM library_documents")
    suspend fun deleteAllLibraryDocuments()

    @Query("DELETE FROM conversations")
    suspend fun deleteAllConversations()

    @Query("DELETE FROM providers")
    suspend fun deleteAllProviders()

    @Query("DELETE FROM experts")
    suspend fun deleteAllExperts()
}
