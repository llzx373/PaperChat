package com.paperchat.data.usage

import com.paperchat.data.settings.ModelPrice

data class MessageUsageRow(
    val messageId: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val totalTokens: Long,
    val requestCount: Int,
    val unreportedCount: Int,
    val reportedDurationMs: Long,
    val providerName: String = "",
    val modelApiName: String = "",
    /** 只有输入与输出 Token 都回报的记录才计入成本估算，缺一个就不估算。 */
    val measuredInputTokens: Long = 0,
    val measuredOutputTokens: Long = 0,
    val measuredCount: Int = 0,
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
    val providerName: String = "",
    val modelApiName: String = "",
    val costInputTokens: Long? = null,
    val costOutputTokens: Long? = null,
    /** R-08：按当前单价算出的估算成本；未设置单价或 Token 缺失时为 null。 */
    val cost: CostLine? = null,
) {
    val fullyUnreported: Boolean
        get() = requestCount > 0 && unreportedCount >= requestCount

    val hasSpeed: Boolean
        get() = tokensPerSecond != null && tokensPerSecond > 0.0
}

data class ConversationUsage(
    val total: UsageSummary = UsageSummary(),
    val byKind: Map<String, UsageSummary> = emptyMap(),
    /** R-08：本会话估算成本，按币种分别汇总。 */
    val cost: CostSummary = CostSummary(),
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
    val costRows: List<UsageCostRow> = emptyList(),
)

/**
 * R-08：按当前单价重算本会话的估算成本。
 *
 * 不缓存结果 —— 单价变化时重新调用一次即可让上下文弹窗与单条回答一起刷新。
 */
fun ConversationUsageSnapshot.withCosts(prices: List<ModelPrice>): ConversationUsageSnapshot {
    val lookup = CostCalculator.lookup(prices)
    return ConversationUsageSnapshot(
        messages = messages.mapValues { (_, usage) ->
            val price = lookup[CostCalculator.keyOf(usage.providerName, usage.modelApiName)]
            usage.copy(
                cost = CostCalculator.estimate(usage.costInputTokens, usage.costOutputTokens, price),
            )
        },
        usage = usage.copy(cost = CostCalculator.estimate(costRows, prices)),
        costRows = costRows,
    )
}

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
        providerName = providerName,
        modelApiName = modelApiName,
        costInputTokens = measuredInputTokens.takeIf { measuredCount > 0 },
        costOutputTokens = measuredOutputTokens.takeIf { measuredCount > 0 },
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
