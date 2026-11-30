package com.paperchat.data.context

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ContextUsageTest {
    @Test
    fun detectsInputAndOutputExceedingModelWindow() {
        val usage = ContextUsage(
            usedTokens = 95,
            limitTokens = 120,
            contextWindow = 100,
            outputReserve = 10,
        )

        assertThat(usage.overBudget).isFalse()
        assertThat(usage.exceedsModelContext).isTrue()
    }

    @Test
    fun fitsWhenInputPlusOutputIsWithinWindow() {
        val usage = ContextUsage(
            usedTokens = 80,
            limitTokens = 120,
            contextWindow = 100,
            outputReserve = 10,
        )

        assertThat(usage.exceedsModelContext).isFalse()
    }
}
