package com.paperchat.data.prompt

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.ExpertEntity
import com.paperchat.data.ExpertRule
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class SystemPromptBuilderTest {
    private val now = ZonedDateTime.of(2026, 11, 9, 15, 30, 0, 0, ZoneId.of("Asia/Shanghai"))

    @Test
    fun defaultPromptKeepsBaseRulesAndTimeWhenSearchIsActive() {
        val prompt = SystemPromptBuilder.build(
            expert = null,
            continuation = false,
            searchActive = true,
            now = now,
        )

        assertThat(prompt).contains(SystemPromptBuilder.BASE_IDENTITY)
        assertThat(prompt).contains(SystemPromptBuilder.FORMAT_RULE)
        assertThat(prompt).contains(SystemPromptBuilder.ACCURACY_RULE)
        assertThat(prompt).contains(SystemPromptBuilder.ATTACHMENT_RULE)
        assertThat(prompt).contains(SystemPromptBuilder.SEARCH_RULE)
        assertThat(prompt).contains("当前时间：2026-11-09 15:30")
        assertThat(prompt).contains("时区：Asia/Shanghai（UTC+08:00）")
    }

    @Test
    fun defaultPromptOmitsSearchWhenInactive() {
        val prompt = SystemPromptBuilder.build(
            expert = null,
            continuation = false,
            searchActive = false,
            now = now,
        )

        assertThat(prompt).doesNotContain(SystemPromptBuilder.SEARCH_RULE)
        assertThat(prompt).doesNotContain("当前时间")
        assertThat(prompt).contains(SystemPromptBuilder.BASE_IDENTITY)
    }

    @Test
    fun expertWithoutRulesUsesOnlyExpertText() {
        val prompt = SystemPromptBuilder.build(
            expert = expert("只输出译文。", ""),
            continuation = false,
            searchActive = false,
            now = now,
        )

        assertThat(prompt).isEqualTo("只输出译文。")
    }

    @Test
    fun expertAppendsOnlyEnabledRules() {
        val prompt = SystemPromptBuilder.build(
            expert = expert(
                "你是一位编辑。",
                "${ExpertRule.FORMAT},${ExpertRule.ACCURACY}",
            ),
            continuation = false,
            searchActive = false,
            now = now,
        )

        assertThat(prompt).startsWith("你是一位编辑。")
        assertThat(prompt).contains(SystemPromptBuilder.FORMAT_RULE)
        assertThat(prompt).contains(SystemPromptBuilder.ACCURACY_RULE)
        assertThat(prompt).doesNotContain(SystemPromptBuilder.ATTACHMENT_RULE)
        assertThat(prompt).doesNotContain(SystemPromptBuilder.SEARCH_RULE)
        assertThat(prompt).doesNotContain(SystemPromptBuilder.BASE_IDENTITY)
        assertThat(prompt.indexOf(SystemPromptBuilder.FORMAT_RULE))
            .isLessThan(prompt.indexOf(SystemPromptBuilder.ACCURACY_RULE))
    }

    @Test
    fun expertSearchRuleRequiresActiveSearch() {
        val expert = expert("你是助手。", ExpertRule.SEARCH)

        val inactive = SystemPromptBuilder.build(
            expert = expert,
            continuation = false,
            searchActive = false,
            now = now,
        )
        val active = SystemPromptBuilder.build(
            expert = expert,
            continuation = false,
            searchActive = true,
            now = now,
        )

        assertThat(inactive).doesNotContain(SystemPromptBuilder.SEARCH_RULE)
        assertThat(inactive).doesNotContain("当前时间")
        assertThat(active).contains(SystemPromptBuilder.SEARCH_RULE)
        assertThat(active).contains("当前时间：2026-11-09 15:30")
    }

    @Test
    fun continuationIsAppendedForDefaultAndExpertPrompts() {
        val default = SystemPromptBuilder.build(
            expert = null,
            continuation = true,
            searchActive = false,
            now = now,
        )
        val expert = SystemPromptBuilder.build(
            expert = expert("你是助手。", ""),
            continuation = true,
            searchActive = false,
            now = now,
        )

        assertThat(default).contains(SystemPromptBuilder.CONTINUATION_RULE)
        assertThat(expert).contains(SystemPromptBuilder.CONTINUATION_RULE)
    }

    @Test
    fun blankExpertPromptFallsBackToDefault() {
        val prompt = SystemPromptBuilder.build(
            expert = expert("   ", ExpertRule.DEFAULT_SET),
            continuation = false,
            searchActive = false,
            now = now,
        )

        assertThat(prompt).contains(SystemPromptBuilder.BASE_IDENTITY)
    }

    @Test
    fun expertRulesNormalizeDropsUnknownAndKeepsOrder() {
        assertThat(
            ExpertRule.normalize("SEARCH, unknown, FORMAT,SEARCH"),
        ).isEqualTo("FORMAT,SEARCH")
        assertThat(ExpertRule.normalize("")).isEmpty()
        assertThat(ExpertRule.isEnabled("FORMAT,SEARCH", ExpertRule.SEARCH)).isTrue()
        assertThat(ExpertRule.isEnabled("FORMAT", ExpertRule.SEARCH)).isFalse()
        assertThat(
            ExpertRule.toggle("FORMAT,SEARCH", ExpertRule.SEARCH, false),
        ).isEqualTo("FORMAT")
        assertThat(
            ExpertRule.toggle("FORMAT", ExpertRule.ACCURACY, true),
        ).isEqualTo("FORMAT,ACCURACY")
    }

    private fun expert(prompt: String, rules: String): ExpertEntity = ExpertEntity(
        id = "expert",
        name = "测试专家",
        description = "",
        prompt = prompt,
        rules = rules,
        builtIn = false,
        sortOrder = 0,
        createdAt = 0L,
        updatedAt = 0L,
    )
}
