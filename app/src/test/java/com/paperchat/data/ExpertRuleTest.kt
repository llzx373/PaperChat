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
        assertThat(without).isEqualTo("FORMAT,ACCURACY,ATTACHMENTS,SEARCH,MAP")
        assertThat(ExpertRule.isEnabled(without, ExpertRule.CLARIFY)).isFalse()
        assertThat(ExpertRule.toggle(without, ExpertRule.CLARIFY, true))
            .isEqualTo(ExpertRule.DEFAULT_SET)
    }

    @Test
    fun mapRuleIsPartOfAllAndDefaultSet() {
        assertThat(ExpertRule.all).contains(ExpertRule.MAP)
        assertThat(ExpertRule.DEFAULT_SET.split(',')).contains(ExpertRule.MAP)
        assertThat(ExpertRule.isEnabled(ExpertRule.DEFAULT_SET, ExpertRule.MAP)).isTrue()
    }

    @Test
    fun withMapDefaultsInheritsSearchRule() {
        assertThat(ExpertRule.withMapDefaults(null)).isEqualTo("MAP")
        assertThat(ExpertRule.withMapDefaults("")).isEqualTo("MAP")
        assertThat(ExpertRule.withMapDefaults("FORMAT,SEARCH"))
            .isEqualTo("FORMAT,SEARCH,MAP")
        assertThat(ExpertRule.withMapDefaults("FORMAT"))
            .isEqualTo("FORMAT")
        assertThat(ExpertRule.withMapDefaults("FORMAT,SEARCH,MAP"))
            .isEqualTo("FORMAT,SEARCH,MAP")
    }

    @Test
    fun withMapDefaultsKeepsSearchDisabledUser() {
        assertThat(ExpertRule.isEnabled(ExpertRule.withMapDefaults("FORMAT,ACCURACY"), ExpertRule.MAP))
            .isFalse()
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
