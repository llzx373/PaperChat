package com.paperchat.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ContextCapsuleDao {
    @Query("SELECT * FROM context_capsules WHERE conversationId = :conversationId ORDER BY createdAt ASC, rowid ASC")
    fun observeForConversation(conversationId: String): Flow<List<ContextCapsuleEntity>>

    @Query("SELECT * FROM context_capsules WHERE conversationId = :conversationId ORDER BY createdAt ASC, rowid ASC")
    suspend fun getForConversation(conversationId: String): List<ContextCapsuleEntity>

    @Query("SELECT * FROM context_capsules WHERE id = :id LIMIT 1")
    suspend fun get(id: String): ContextCapsuleEntity?

    @Query("SELECT * FROM context_capsules")
    suspend fun getAll(): List<ContextCapsuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(capsule: ContextCapsuleEntity)

    @Query("DELETE FROM context_capsules WHERE id = :id")
    suspend fun delete(id: String)
}
