package com.paperchat.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpertDao {
    @Query("SELECT * FROM experts ORDER BY builtIn DESC, sortOrder ASC, createdAt ASC")
    fun observeExperts(): Flow<List<ExpertEntity>>

    @Query("SELECT * FROM experts WHERE id = :id LIMIT 1")
    suspend fun getExpert(id: String): ExpertEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(expert: ExpertEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(expert: ExpertEntity)

    @Query("DELETE FROM experts WHERE id = :id AND builtIn = 0")
    suspend fun deleteCustom(id: String)
}
