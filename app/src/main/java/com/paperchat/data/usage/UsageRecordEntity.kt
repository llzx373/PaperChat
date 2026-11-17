package com.paperchat.data.usage

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "usage_records",
    indices = [
        Index("createdAt"),
        Index(value = ["providerId", "modelId"]),
        Index("messageId"),
    ],
)
data class UsageRecordEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val completedAt: Long? = null,
    val conversationId: String? = null,
    val messageId: String? = null,
    val providerId: String? = null,
    val providerName: String,
    val modelId: String? = null,
    val modelApiName: String,
    val modelDisplayName: String,
    val protocol: String,
    val requestKind: String,
    val status: String = UsageStatus.RUNNING,
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    val totalTokens: Long? = null,
    val finishReason: String? = null,
    val errorKind: String? = null,
    val firstTokenAt: Long? = null,
)

object UsageKind {
    const val CHAT = "CHAT"
    const val CONTINUE = "CONTINUE"
    const val COMPACT = "COMPACT"
    const val CLARIFY = "CLARIFY"
    const val CONNECTION_TEST = "CONNECTION_TEST"
}

object UsageStatus {
    const val RUNNING = "RUNNING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val STOPPED = "STOPPED"
    const val INTERRUPTED = "INTERRUPTED"
}

data class UsageDayStat(
    val day: String,
    val requestCount: Int,
    val completedCount: Int,
    val failedCount: Int,
    val stoppedCount: Int,
    val inputTokens: Long,
    val outputTokens: Long,
    val totalTokens: Long,
    val unreportedCount: Int,
)

data class UsageModelStat(
    val providerId: String?,
    val modelId: String?,
    val providerName: String,
    val modelApiName: String,
    val modelDisplayName: String,
    val requestCount: Int,
    val inputTokens: Long,
    val outputTokens: Long,
    val totalTokens: Long,
    val unreportedCount: Int,
)

data class UsageSummary(
    val requestCount: Int = 0,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val stoppedCount: Int = 0,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val totalTokens: Long = 0,
    val unreportedCount: Int = 0,
) {
    companion object {
        fun from(days: Iterable<UsageDayStat>): UsageSummary {
            val items = days.toList()
            return UsageSummary(
                requestCount = items.sumOf { it.requestCount },
                completedCount = items.sumOf { it.completedCount },
                failedCount = items.sumOf { it.failedCount },
                stoppedCount = items.sumOf { it.stoppedCount },
                inputTokens = items.sumOf { it.inputTokens },
                outputTokens = items.sumOf { it.outputTokens },
                totalTokens = items.sumOf { it.totalTokens },
                unreportedCount = items.sumOf { it.unreportedCount },
            )
        }
    }
}
