package com.paperchat.data.settings

import com.google.common.truth.Truth.assertThat
import com.paperchat.network.ProviderProtocol
import org.junit.Test

class GenerationOverridesTest {
    @Test
    fun conversationOverridesWinWhileUnsetValuesFollowGlobalAndModel() {
        val global = GenerationOverrides(
            temperature = 0.4f,
            topP = 0.8f,
            topK = 20,
            maxOutputTokens = 3000,
            frequencyPenalty = 0.2f,
            reasoningEffort = "low",
        )
        val conversation = GenerationOverrides(
            temperature = 1.1f,
            maxOutputTokens = 5000,
            thinkingBudget = 2048,
        )

        val resolved = GenerationParams.resolve(global, conversation, modelMaxOutputTokens = 4096)

        assertThat(resolved.temperature).isEqualTo(1.1f)
        assertThat(resolved.topP).isEqualTo(0.8f)
        assertThat(resolved.topK).isEqualTo(20)
        assertThat(resolved.maxOutputTokens).isEqualTo(5000)
        assertThat(resolved.frequencyPenalty).isEqualTo(0.2f)
        assertThat(resolved.reasoningEffort).isEqualTo("low")
        assertThat(resolved.thinkingBudget).isEqualTo(2048)
    }

    @Test
    fun globalFallbackAndModelOutputArePreserved() {
        val resolved = GenerationParams.resolve(
            global = GenerationOverrides(temperature = 0.3f),
            conversation = null,
            modelMaxOutputTokens = 8192,
        )

        assertThat(resolved.temperature).isEqualTo(0.3f)
        assertThat(resolved.maxOutputTokens).isEqualTo(8192)
        assertThat(resolved.topP).isNull()
        assertThat(resolved.reasoningEffort).isNull()
    }

    @Test
    fun sanitizesRangesAndDetectsEmptyOverrides() {
        val overrides = GenerationOverrides(
            temperature = 4f,
            topP = -1f,
            topK = 0,
            maxOutputTokens = 0,
            frequencyPenalty = 5f,
            presencePenalty = -5f,
            reasoningEffort = "unsupported",
            thinkingBudget = 0,
        ).sanitized()

        assertThat(overrides.temperature).isEqualTo(2f)
        assertThat(overrides.topP).isEqualTo(0f)
        assertThat(overrides.topK).isEqualTo(1)
        assertThat(overrides.maxOutputTokens).isEqualTo(1)
        assertThat(overrides.frequencyPenalty).isEqualTo(2f)
        assertThat(overrides.presencePenalty).isEqualTo(-2f)
        assertThat(overrides.reasoningEffort).isNull()
        assertThat(overrides.thinkingBudget).isEqualTo(1)
        assertThat(GenerationOverrides().isEmpty()).isTrue()
        assertThat(GenerationOverrides(temperature = 0.7f).isEmpty()).isFalse()
    }

    @Test
    fun protocolCapabilitiesMatchRequestMapping() {
        assertThat(GenerationCapabilities.supportsPenalties(ProviderProtocol.OPENAI.id)).isTrue()
        assertThat(GenerationCapabilities.supportsPenalties(ProviderProtocol.OPENAI_RESPONSES.id)).isFalse()
        assertThat(GenerationCapabilities.supportsPenalties(ProviderProtocol.ANTHROPIC.id)).isFalse()
        assertThat(GenerationCapabilities.supportsThinkingBudget(ProviderProtocol.ANTHROPIC.id)).isTrue()
        assertThat(GenerationCapabilities.supportsReasoningEffort(ProviderProtocol.OPENAI_RESPONSES.id)).isTrue()
        assertThat(GenerationCapabilities.supportsReasoningEffort(ProviderProtocol.ANTHROPIC.id)).isFalse()
    }
}
