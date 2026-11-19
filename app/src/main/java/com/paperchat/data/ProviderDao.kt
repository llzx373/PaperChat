package com.paperchat.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY isDefault DESC, sortOrder ASC, createdAt ASC")
    fun observeProviders(): Flow<List<ProviderEntity>>

    @Query(
        "SELECT m.*, p.name AS providerName, p.protocol AS providerProtocol " +
            "FROM models m INNER JOIN providers p ON m.providerId = p.id " +
            "WHERE m.enabled = 1 AND m.hidden = 0 AND m.available = 1 AND p.enabled = 1 " +
            "ORDER BY p.isDefault DESC, p.sortOrder ASC, m.isDefault DESC, m.sortOrder ASC, m.displayName ASC",
    )
    fun observeEnabledModels(): Flow<List<EnabledModel>>

    @Query(
        "SELECT m.*, p.name AS providerName " +
            "FROM models m INNER JOIN providers p ON m.providerId = p.id " +
            "ORDER BY p.sortOrder ASC, p.createdAt ASC, m.sortOrder ASC, m.displayName ASC",
    )
    fun observeAllModels(): Flow<List<ModelWithProvider>>

    @Query("SELECT * FROM models WHERE providerId = :providerId ORDER BY isDefault DESC, enabled DESC, curated DESC, sortOrder ASC, displayName ASC")
    fun observeModels(providerId: String): Flow<List<ModelEntity>>

    @Query(
        "SELECT providerId, " +
            "COALESCE(SUM(CASE WHEN hidden = 0 THEN 1 ELSE 0 END), 0) AS total, " +
            "COALESCE(SUM(CASE WHEN enabled = 1 AND hidden = 0 AND available = 1 THEN 1 ELSE 0 END), 0) AS enabled " +
            "FROM models GROUP BY providerId",
    )
    fun observeModelCounts(): Flow<List<ProviderModelCount>>

    @Query("SELECT * FROM providers ORDER BY isDefault DESC, sortOrder ASC, createdAt ASC")
    suspend fun getProviders(): List<ProviderEntity>

    @Query("SELECT COUNT(*) FROM providers")
    suspend fun countProviders(): Int

    @Query("SELECT * FROM providers WHERE id = :id LIMIT 1")
    suspend fun getProvider(id: String): ProviderEntity?

    @Query("SELECT * FROM providers WHERE name = :name LIMIT 1")
    suspend fun getProviderByName(name: String): ProviderEntity?

    @Query("SELECT * FROM providers WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultProvider(): ProviderEntity?

    @Query("SELECT * FROM providers WHERE isLocked = 1 LIMIT 1")
    suspend fun getLockedProvider(): ProviderEntity?

    @Query("SELECT * FROM providers WHERE enabled = 1 ORDER BY isDefault DESC, sortOrder ASC LIMIT 1")
    suspend fun getFirstEnabledProvider(): ProviderEntity?

    @Query("SELECT * FROM models WHERE providerId = :providerId ORDER BY sortOrder ASC, displayName ASC")
    suspend fun getModels(providerId: String): List<ModelEntity>

    @Query("SELECT * FROM models WHERE id = :id LIMIT 1")
    suspend fun getModel(id: String): ModelEntity?

    @Query("SELECT * FROM models WHERE providerId = :providerId AND apiName = :apiName LIMIT 1")
    suspend fun getModelByApiName(providerId: String, apiName: String): ModelEntity?

    @Query("SELECT * FROM models WHERE providerId = :providerId AND isDefault = 1 LIMIT 1")
    suspend fun getDefaultModel(providerId: String): ModelEntity?

    @Query(
        "SELECT * FROM models WHERE providerId = :providerId AND enabled = 1 " +
            "AND hidden = 0 AND available = 1 ORDER BY isDefault DESC, sortOrder ASC LIMIT 1",
    )
    suspend fun getUsableModel(providerId: String): ModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProvider(provider: ProviderEntity)

    @Update
    suspend fun updateProvider(provider: ProviderEntity)

    @Delete
    suspend fun deleteProvider(provider: ProviderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertModel(model: ModelEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertModels(models: List<ModelEntity>)

    @Update
    suspend fun updateModel(model: ModelEntity)

    @Delete
    suspend fun deleteModel(model: ModelEntity)

    @Query("DELETE FROM models WHERE providerId = :providerId")
    suspend fun deleteModelsForProvider(providerId: String)

    @Query("UPDATE providers SET isDefault = CASE WHEN id = :id THEN 1 ELSE 0 END")
    suspend fun setDefaultProvider(id: String)

    @Query("UPDATE providers SET isDefault = 0")
    suspend fun clearDefaultProviders()

    @Query("UPDATE models SET isDefault = CASE WHEN id = :modelId THEN 1 ELSE 0 END WHERE providerId = :providerId")
    suspend fun setDefaultModel(providerId: String, modelId: String)

    @Query("UPDATE models SET isDefault = 0 WHERE providerId = :providerId")
    suspend fun clearDefaultModels(providerId: String)

    @Query("UPDATE models SET available = 0 WHERE providerId = :providerId AND source = 'fetched'")
    suspend fun markAllFetchedUnavailable(providerId: String)

    @Query(
        "UPDATE models SET available = 0 WHERE providerId = :providerId " +
            "AND source = 'fetched' AND apiName NOT IN (:seen)",
    )
    suspend fun markFetchedUnavailable(providerId: String, seen: List<String>)

    @Query(
        "UPDATE providers SET lastTestAt = :at, lastTestOk = :ok, lastTestMessage = :message " +
            "WHERE id = :id",
    )
    suspend fun updateProviderTest(id: String, at: Long, ok: Boolean, message: String?)

    @Query("UPDATE conversations SET providerId = :providerId, modelId = :modelId WHERE id = :id")
    suspend fun updateConversationModel(id: String, providerId: String, modelId: String)

    @Query("UPDATE conversations SET providerId = NULL, modelId = NULL WHERE providerId = :providerId")
    suspend fun clearConversationProvider(providerId: String)

    @Query("UPDATE conversations SET modelId = NULL WHERE modelId = :modelId")
    suspend fun clearConversationModel(modelId: String)

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getConversation(id: String): ConversationEntity?
}
