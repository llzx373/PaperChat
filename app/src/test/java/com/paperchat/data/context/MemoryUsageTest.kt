package com.paperchat.data.context

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.prompt.SystemPromptBuilder
import org.junit.Test

/** R-09：长期记忆的 Token 只做拆分说明，不重复计入已用。 */
class MemoryUsageTest {
    private val memory = "称呼我老师；用简体中文；回答先给结论。"

    @Test
    fun memoryTokensCountsTheInjectedBlockOnce() {
        val systemPrompt = SystemPromptBuilder.build(
            expert = null,
            continuation = false,
            searchActive = false,
            memory = memory,
        )
        val withMemory = estimate(
            systemPrompt = systemPrompt,
            memoryEnabled = true,
            memoryText = memory,
        )

        assertThat(withMemory.usage.memoryTokens).isGreaterThan(0)
        assertThat(withMemory.usage.memoryTokens)
            .isEqualTo(TokenEstimator.estimate(SystemPromptBuilder.memoryBlock(memory)!!))
        // 记忆块在 systemTokens 内，不重复计入 usedTokens。
        assertThat(withMemory.usage.usedTokens).isEqualTo(withMemory.usage.systemTokens)
        assertThat(withMemory.usage.memoryTokens).isAtMost(withMemory.usage.systemTokens)
    }

    @Test
    fun disabledSwitchOrBlankTextGivesZeroMemoryTokens() {
        val systemPrompt = SystemPromptBuilder.build(
            expert = null,
            continuation = false,
            searchActive = false,
            memory = memory,
        )

        val disabled = estimate(systemPrompt = systemPrompt, memoryEnabled = false, memoryText = memory)
        val blank = estimate(systemPrompt = systemPrompt, memoryEnabled = true, memoryText = "   \n ")
        val defaultOnly = estimate(systemPrompt = systemPrompt)

        assertThat(disabled.usage.memoryTokens).isEqualTo(0)
        assertThat(blank.usage.memoryTokens).isEqualTo(0)
        assertThat(defaultOnly.usage.memoryTokens).isEqualTo(0)
    }

    @Test
    fun memoryIncreasesSystemTokensButNotTwice() {
        val withoutMemory = estimate(
            systemPrompt = SystemPromptBuilder.build(
                expert = null,
                continuation = false,
                searchActive = false,
            ),
        )
        val withMemoryPrompt = SystemPromptBuilder.build(
            expert = null,
            continuation = false,
            searchActive = false,
            memory = memory,
        )
        val withMemory = estimate(
            systemPrompt = withMemoryPrompt,
            memoryEnabled = true,
            memoryText = memory,
        )

        assertThat(withMemory.usage.systemTokens).isGreaterThan(withoutMemory.usage.systemTokens)
        assertThat(withMemory.usage.usedTokens - withoutMemory.usage.usedTokens)
            .isEqualTo(withMemory.usage.systemTokens - withoutMemory.usage.systemTokens)
        assertThat(withMemory.usage.memoryTokens).isLessThan(withMemory.usage.usedTokens)
    }

    private fun estimate(
        systemPrompt: String = "system",
        memoryEnabled: Boolean = false,
        memoryText: String = "",
    ): ContextEstimate = ContextUsageEstimator.estimate(
        history = emptyList(),
        capsules = emptyList(),
        attachments = emptyMap(),
        clarificationBlocks = emptyMap(),
        systemPrompt = systemPrompt,
        contextWindow = 128_000,
        maxOutputTokens = 8_192,
        budgetEnabled = true,
        searchActive = false,
        minKeep = 4,
        recentToKeep = 8,
        memoryEnabled = memoryEnabled,
        memoryText = memoryText,
    )
}
