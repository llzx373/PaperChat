package com.paperchat.network

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class TokenUsage(
    val inputTokens: Long?,
    val outputTokens: Long?,
    val totalTokens: Long?,
)

internal fun JsonObject.readUsage(
    inputKey: String,
    outputKey: String,
    totalKey: String,
): TokenUsage? = (this["usage"] as? JsonObject)?.readTokenUsage(inputKey, outputKey, totalKey)

internal fun JsonObject.readTokenUsage(
    inputKey: String,
    outputKey: String,
    totalKey: String,
): TokenUsage? {
    val input = this[inputKey]?.jsonPrimitive?.longOrNull
    val output = this[outputKey]?.jsonPrimitive?.longOrNull
    val total = this[totalKey]?.jsonPrimitive?.longOrNull
    if (input == null && output == null && total == null) return null
    return TokenUsage(
        inputTokens = input,
        outputTokens = output,
        totalTokens = total ?: if (input != null && output != null) input + output else null,
    )
}
