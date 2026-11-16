package com.paperchat.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExpertRuleTest {

    @Test
    fun clarifyRuleIsPartOfAllAndDefaultSet() {
        assertThat(ExpertRule.all).contains(ExpertRule.CLARIFY)
        assertThat(ExpertRule.DEFAULT_SET.split(',')).contains(ExpertRule.CLARIFY)
        assertThat(ExpertRule.isEnabled(ExpertRule.DEFAULT_SET, ExpertRule.CLARIFY)).isTrue()
    }

    @Test
    fun withClarifyDefaultsHandlesLegacyInputs() {
        assertThat(ExpertRule.withClarifyDefaults(null)).isEqualTo("CLARIFY")
        assertThat(ExpertRule.withClarifyDefaults("")).isEqualTo("CLARIFY")
        assertThat(ExpertRule.withClarifyDefaults("FORMAT"))
            .isEqualTo("FORMAT,CLARIFY")
        assertThat(ExpertRule.withClarifyDefaults("FORMAT,CLARIFY"))
            .isEqualTo("FORMAT,CLARIFY")
        assertThat(ExpertRule.withClarifyDefaults("FORMAT,CLARIFY,FORMAT"))
            .isEqualTo("FORMAT,CLARIFY")
        assertThat(ExpertRule.withClarifyDefaults("FORMAT,UNKNOWN"))
            .isEqualTo("FORMAT,CLARIFY")
    }

    @Test
    fun togglePreservesCanonicalOrder() {
        val without = ExpertRule.toggle(ExpertRule.DEFAULT_SET, ExpertRule.CLARIFY, false)
        assertThat(without).isEqualTo("FORMAT,ACCURACY,ATTACHMENTS,SEARCH")
        assertThat(ExpertRule.isEnabled(without, ExpertRule.CLARIFY)).isFalse()
        assertThat(ExpertRule.toggle(without, ExpertRule.CLARIFY, true))
            .isEqualTo(ExpertRule.DEFAULT_SET)
    }

    @Test
    fun builtInSeedsDeclareClarifyExplicitly() {
        val expected = mapOf(
            "builtin-writer" to true,
            "builtin-translator" to true,
            "builtin-coder" to true,
            "builtin-tutor" to true,
            "builtin-summarizer" to false,
        )
        expected.forEach { (id, clarify) ->
            val seed = ExpertSeeds.all.first { it.id == id }
            assertThat(ExpertRule.isEnabled(seed.rules, ExpertRule.CLARIFY)).isEqualTo(clarify)
        }
    }
}
