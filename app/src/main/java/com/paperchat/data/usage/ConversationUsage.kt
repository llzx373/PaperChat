package com.paperchat.data.usage

data class MessageUsageRow(
    val messageId: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val totalTokens: Long,
    val requestCount: Int,
    val unreportedCount: Int,
    val reportedDurationMs: Long,
)

data class UsageKindRow(
    val requestKind: String,
    val requestCount: Int,
    val completedCount: Int,
    val failedCount: Int,
    val stoppedCount: Int,
    val inputTokens: Long,
    val outputTokens: Long,
    val totalTokens: Long,
    val unreportedCount: Int,
)

data class MessageUsage(
    val inputTokens: Long,
    val outputTokens: Long,
    val totalTokens: Long,
    val requestCount: Int,
    val unreportedCount: Int,
    val tokensPerSecond: Double?,
) {
    val fullyUnreported: Boolean
        get() = requestCount > 0 && unreportedCount >= requestCount

    val hasSpeed: Boolean
        get() = tokensPerSecond != null && tokensPerSecond > 0.0
}

data class ConversationUsage(
    val total: UsageSummary = UsageSummary(),
    val byKind: Map<String, UsageSummary> = emptyMap(),
) {
    fun summaryFor(kind: String): UsageSummary? = byKind[normalizeKind(kind)]

    companion object {
        fun from(rows: List<UsageKindRow>): ConversationUsage {
            val total = rows.fold(UsageSummary()) { acc, row -> acc + row.toSummary() }
            val byKind = rows.groupBy { normalizeKind(it.requestKind) }
                .mapValues { (_, items) ->
                    items.fold(UsageSummary()) { acc, row -> acc + row.toSummary() }
                }
            return ConversationUsage(total = total, byKind = byKind)
        }
    }
}

data class ConversationUsageSnapshot(
    val messages: Map<String, MessageUsage>,
    val usage: ConversationUsage,
)

internal fun MessageUsageRow.toMessageUsage(): MessageUsage {
    val speed = if (outputTokens > 0 && reportedDurationMs >= MIN_SPEED_DURATION_MS) {
        outputTokens * 1000.0 / reportedDurationMs
    } else {
        null
    }
    return MessageUsage(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = totalTokens,
        requestCount = requestCount,
        unreportedCount = unreportedCount,
        tokensPerSecond = speed,
    )
}

private fun UsageKindRow.toSummary(): UsageSummary = UsageSummary(
    requestCount = requestCount,
    completedCount = completedCount,
    failedCount = failedCount,
    stoppedCount = stoppedCount,
    inputTokens = inputTokens,
    outputTokens = outputTokens,
    totalTokens = totalTokens,
    unreportedCount = unreportedCount,
)

private fun normalizeKind(kind: String): String =
    if (kind == UsageKind.CONTINUE) UsageKind.CHAT else kind

private operator fun UsageSummary.plus(other: UsageSummary): UsageSummary = UsageSummary(
    requestCount = requestCount + other.requestCount,
    completedCount = completedCount + other.completedCount,
    failedCount = failedCount + other.failedCount,
    stoppedCount = stoppedCount + other.stoppedCount,
    inputTokens = inputTokens + other.inputTokens,
    outputTokens = outputTokens + other.outputTokens,
    totalTokens = totalTokens + other.totalTokens,
    unreportedCount = unreportedCount + other.unreportedCount,
)

private const val MIN_SPEED_DURATION_MS = 100L
