package com.paperchat.data.usage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

private const val TOTAL_TOKENS = """
    COALESCE(totalTokens,
        CASE WHEN inputTokens IS NOT NULL AND outputTokens IS NOT NULL
            THEN inputTokens + outputTokens ELSE 0 END)
"""

private const val DAY_SELECT = """
    date(createdAt / 1000, 'unixepoch', 'localtime') AS day,
    COUNT(*) AS requestCount,
    COALESCE(SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completedCount,
    COALESCE(SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END), 0) AS failedCount,
    COALESCE(SUM(CASE WHEN status IN ('STOPPED', 'INTERRUPTED') THEN 1 ELSE 0 END), 0) AS stoppedCount,
    COALESCE(SUM(inputTokens), 0) AS inputTokens,
    COALESCE(SUM(outputTokens), 0) AS outputTokens,
    COALESCE(SUM($TOTAL_TOKENS), 0) AS totalTokens,
    COALESCE(SUM(CASE WHEN inputTokens IS NULL AND outputTokens IS NULL AND totalTokens IS NULL
        THEN 1 ELSE 0 END), 0) AS unreportedCount
"""

@Dao
interface UsageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: UsageRecordEntity)

    @Query(
        """
        UPDATE usage_records SET completedAt = :completedAt, status = :status,
            inputTokens = :inputTokens, outputTokens = :outputTokens, totalTokens = :totalTokens,
            finishReason = :finishReason, errorKind = NULL, firstTokenAt = :firstTokenAt
        WHERE id = :id
        """,
    )
    suspend fun complete(
        id: String,
        completedAt: Long,
        status: String,
        inputTokens: Long?,
        outputTokens: Long?,
        totalTokens: Long?,
        finishReason: String?,
        firstTokenAt: Long?,
    )

    @Query(
        """
        UPDATE usage_records SET completedAt = :completedAt, status = :status,
            errorKind = :errorKind
        WHERE id = :id
        """,
    )
    suspend fun finishWithoutUsage(id: String, completedAt: Long, status: String, errorKind: String? = null)

    @Query(
        """
        UPDATE usage_records SET status = 'INTERRUPTED', completedAt = :completedAt,
            errorKind = 'PROCESS_INTERRUPTED'
        WHERE status = 'RUNNING'
        """,
    )
    suspend fun markInterrupted(completedAt: Long)

    @Query(
        """
        SELECT $DAY_SELECT FROM usage_records
        WHERE createdAt >= :start AND createdAt < :end
            AND (:kind IS NULL OR requestKind = :kind OR (:kind = 'CHAT' AND requestKind = 'CONTINUE'))
        GROUP BY day ORDER BY day ASC
        """,
    )
    fun observeDays(start: Long, end: Long, kind: String?): Flow<List<UsageDayStat>>

    @Query(
        """
        SELECT providerId, modelId, providerName, modelApiName, modelDisplayName,
            COUNT(*) AS requestCount,
            COALESCE(SUM(inputTokens), 0) AS inputTokens,
            COALESCE(SUM(outputTokens), 0) AS outputTokens,
            COALESCE(SUM($TOTAL_TOKENS), 0) AS totalTokens,
            COALESCE(SUM(CASE WHEN inputTokens IS NULL AND outputTokens IS NULL AND totalTokens IS NULL
                THEN 1 ELSE 0 END), 0) AS unreportedCount
        FROM usage_records
        WHERE createdAt >= :start AND createdAt < :end
            AND (:kind IS NULL OR requestKind = :kind OR (:kind = 'CHAT' AND requestKind = 'CONTINUE'))
        GROUP BY providerId, modelId, providerName, modelApiName, modelDisplayName
        ORDER BY totalTokens DESC, requestCount DESC, providerName ASC, modelDisplayName ASC
        """,
    )
    fun observeModels(start: Long, end: Long, kind: String?): Flow<List<UsageModelStat>>

    @Query(
        """
        SELECT messageId AS messageId,
            SUM(COALESCE(inputTokens, 0)) AS inputTokens,
            SUM(COALESCE(outputTokens, 0)) AS outputTokens,
            SUM(COALESCE(totalTokens,
                COALESCE(inputTokens, 0) + COALESCE(outputTokens, 0))) AS totalTokens,
            COUNT(*) AS requestCount,
            SUM(CASE WHEN inputTokens IS NULL AND outputTokens IS NULL AND totalTokens IS NULL
                THEN 1 ELSE 0 END) AS unreportedCount,
            SUM(CASE WHEN outputTokens IS NOT NULL AND completedAt IS NOT NULL
                THEN CASE WHEN completedAt > COALESCE(firstTokenAt, createdAt)
                    THEN completedAt - COALESCE(firstTokenAt, createdAt) ELSE 0 END
                ELSE 0 END) AS reportedDurationMs
        FROM usage_records
        WHERE conversationId = :conversationId
            AND messageId IS NOT NULL
            AND requestKind IN ('CHAT', 'CONTINUE')
        GROUP BY messageId
        """,
    )
    fun observeMessageUsage(conversationId: String): Flow<List<MessageUsageRow>>

    @Query(
        """
        SELECT requestKind AS requestKind,
            COUNT(*) AS requestCount,
            SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END) AS completedCount,
            SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END) AS failedCount,
            SUM(CASE WHEN status IN ('STOPPED', 'INTERRUPTED') THEN 1 ELSE 0 END) AS stoppedCount,
            SUM(COALESCE(inputTokens, 0)) AS inputTokens,
            SUM(COALESCE(outputTokens, 0)) AS outputTokens,
            SUM(COALESCE(totalTokens,
                COALESCE(inputTokens, 0) + COALESCE(outputTokens, 0))) AS totalTokens,
            SUM(CASE WHEN inputTokens IS NULL AND outputTokens IS NULL AND totalTokens IS NULL
                THEN 1 ELSE 0 END) AS unreportedCount
        FROM usage_records
        WHERE conversationId = :conversationId
        GROUP BY requestKind
        """,
    )
    fun observeKindUsage(conversationId: String): Flow<List<UsageKindRow>>

    @Query("SELECT * FROM usage_records ORDER BY createdAt ASC, id ASC")
    suspend fun getAll(): List<UsageRecordEntity>

    @Query("DELETE FROM usage_records")
    suspend fun clearAll()
}
