package com.paperchat.data.settings

import com.paperchat.network.ProviderProtocol
import kotlinx.serialization.Serializable

@Serializable
data class GenerationOverrides(
    val temperature: Float? = null,
    val topP: Float? = null,
    val topK: Int? = null,
    val maxOutputTokens: Int? = null,
    val frequencyPenalty: Float? = null,
    val presencePenalty: Float? = null,
    val reasoningEffort: String? = null,
    val thinkingBudget: Int? = null,
) {
    fun sanitized(): GenerationOverrides = copy(
        temperature = temperature?.coerceIn(0f, 2f),
        topP = topP?.coerceIn(0f, 1f),
        topK = topK?.coerceAtLeast(1),
        maxOutputTokens = maxOutputTokens?.coerceAtLeast(1),
        frequencyPenalty = frequencyPenalty?.coerceIn(-2f, 2f),
        presencePenalty = presencePenalty?.coerceIn(-2f, 2f),
        reasoningEffort = reasoningEffort?.takeIf { it in reasoningLevels }?.lowercase(),
        thinkingBudget = thinkingBudget?.coerceAtLeast(1),
    )

    fun isEmpty(): Boolean = listOf(
        temperature,
        topP,
        topK,
        maxOutputTokens,
        frequencyPenalty,
        presencePenalty,
        thinkingBudget,
    ).all { it == null } && reasoningEffort.isNullOrBlank()
}

data class GenerationParams(
    val temperature: Float = 0.7f,
    val topP: Float? = null,
    val topK: Int? = null,
    val maxOutputTokens: Int = 4096,
    val frequencyPenalty: Float? = null,
    val presencePenalty: Float? = null,
    val reasoningEffort: String? = null,
    val thinkingBudget: Int? = null,
) {
    companion object {
        fun resolve(
            global: GenerationOverrides,
            conversation: GenerationOverrides?,
            modelMaxOutputTokens: Int,
        ): GenerationParams {
            val globalValues = global.sanitized()
            val conversationValues = conversation?.sanitized()
            return GenerationParams(
                temperature = conversationValues?.temperature ?: globalValues.temperature ?: 0.7f,
                topP = conversationValues?.topP ?: globalValues.topP,
                topK = conversationValues?.topK ?: globalValues.topK,
                maxOutputTokens = conversationValues?.maxOutputTokens
                    ?: globalValues.maxOutputTokens
                    ?: modelMaxOutputTokens,
                frequencyPenalty = conversationValues?.frequencyPenalty ?: globalValues.frequencyPenalty,
                presencePenalty = conversationValues?.presencePenalty ?: globalValues.presencePenalty,
                reasoningEffort = conversationValues?.reasoningEffort ?: globalValues.reasoningEffort,
                thinkingBudget = conversationValues?.thinkingBudget ?: globalValues.thinkingBudget,
            )
        }
    }
}

object GenerationCapabilities {
    fun supportsTopK(protocol: String): Boolean = protocol != ProviderProtocol.OPENAI_RESPONSES.id

    fun supportsPenalties(protocol: String): Boolean = protocol == ProviderProtocol.OPENAI.id

    fun supportsReasoningEffort(protocol: String): Boolean = protocol != ProviderProtocol.ANTHROPIC.id

    fun supportsThinkingBudget(protocol: String): Boolean = protocol == ProviderProtocol.ANTHROPIC.id
}

/** 思考强度档位，从弱到强的唯一值域来源。 */
val REASONING_EFFORT_LEVELS: List<String> =
    listOf("minimal", "low", "medium", "high", "xhigh", "max")

private val reasoningLevels = REASONING_EFFORT_LEVELS.toSet()
