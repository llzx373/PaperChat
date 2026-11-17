package com.paperchat.data.context

import kotlin.math.ceil

object TokenEstimator {
    fun estimate(text: String): Int {
        if (text.isBlank()) return 0

        var weight = 0.0
        text.forEach { ch ->
            weight += when {
                ch.code in 0x2E80..0x9FFF -> 1.0
                ch.code in 0xAC00..0xD7AF -> 1.0
                ch.code in 0xF900..0xFAFF -> 1.0
                ch.isWhitespace() -> 0.1
                ch.isLetterOrDigit() -> 0.28
                else -> 0.35
            }
        }
        return ceil(weight).toInt().coerceAtLeast(1)
    }
}

data class BudgetedHistory<T>(
    val kept: List<T>,
    val omitted: Int,
)

object ContextBudget {
    const val DEFAULT_MAX_TOKENS = 128_000
    const val MESSAGE_OVERHEAD_TOKENS = 4
    const val TOOL_PROMPT_RESERVE_TOKENS = 800

    fun budgetFor(contextWindow: Int): Int {
        if (contextWindow <= 0) return DEFAULT_MAX_TOKENS
        return minOf((contextWindow * 0.8).toInt(), DEFAULT_MAX_TOKENS).coerceAtLeast(1)
    }

    fun inputBudget(
        contextWindow: Int,
        systemTokens: Int,
        maxOutputTokens: Int,
        toolReserveTokens: Int,
        scale: Float = 1f,
    ): Int {
        val reserve = systemTokens.coerceAtLeast(0) +
            maxOutputTokens.coerceAtLeast(1) +
            toolReserveTokens.coerceAtLeast(0)
        val base = (budgetFor(contextWindow) - reserve).coerceAtLeast(1)
        return (base * scale).toInt().coerceAtLeast(1)
    }

    fun <T> selectNewest(
        items: List<T>,
        budget: Int,
        minKeep: Int,
        estimate: (T) -> Int,
    ): BudgetedHistory<T> {
        if (items.isEmpty()) return BudgetedHistory(emptyList(), 0)

        val required = minKeep.coerceIn(0, items.size)
        val safeBudget = budget.coerceAtLeast(1)
        var used = 0
        var keepFrom = items.size

        for (index in items.size - 1 downTo 0) {
            val cost = estimate(items[index]).coerceAtLeast(1)
            val keptCount = items.size - keepFrom
            if (used + cost > safeBudget && keptCount >= required) break
            used += cost
            keepFrom = index
        }

        return BudgetedHistory(
            kept = items.subList(keepFrom, items.size).toList(),
            omitted = keepFrom,
        )
    }
}
