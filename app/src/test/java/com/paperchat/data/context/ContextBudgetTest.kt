package com.paperchat.data.context

import com.paperchat.data.SearchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextBudgetTest {

    @Test
    fun emptyTextHasNoTokens() {
        assertEquals(0, TokenEstimator.estimate(""))
        assertEquals(0, TokenEstimator.estimate("   \n\t"))
    }

    @Test
    fun chineseWeighsMoreThanAscii() {
        val chinese = TokenEstimator.estimate("这是一段中文")
        val ascii = TokenEstimator.estimate("abcdef")

        assertTrue(chinese > ascii)
    }

    @Test
    fun budgetIsCappedAt128k() {
        assertEquals(128_000, ContextBudget.budgetFor(1_048_576))
        assertEquals(51_200, ContextBudget.budgetFor(64_000))
        assertEquals(128_000, ContextBudget.budgetFor(0))
    }

    @Test
    fun keepsNewestMessagesUntilBudgetRunsOut() {
        val items = (1..10).toList()
        val selection = ContextBudget.selectNewest(
            items = items,
            budget = 350,
            minKeep = 2,
            estimate = { 100 },
        )

        assertEquals(listOf(8, 9, 10), selection.kept)
        assertEquals(7, selection.omitted)
    }

    @Test
    fun alwaysKeepsMinimumMessages() {
        val items = (1..10).toList()
        val selection = ContextBudget.selectNewest(
            items = items,
            budget = 150,
            minKeep = 4,
            estimate = { 100 },
        )

        assertEquals(listOf(7, 8, 9, 10), selection.kept)
        assertEquals(6, selection.omitted)
    }

    @Test
    fun keepsEverythingWhenBudgetIsEnough() {
        val items = (1..5).toList()
        val selection = ContextBudget.selectNewest(
            items = items,
            budget = 1_000,
            minKeep = 2,
            estimate = { 100 },
        )

        assertEquals(items, selection.kept)
        assertEquals(0, selection.omitted)
    }

    @Test
    fun emptyHistoryStaysEmpty() {
        val selection = ContextBudget.selectNewest(
            items = emptyList<Int>(),
            budget = 100,
            minKeep = 4,
            estimate = { 10 },
        )

        assertTrue(selection.kept.isEmpty())
        assertEquals(0, selection.omitted)
    }

    @Test
    fun searchModeIsBinaryAndLegacyForceCountsAsOn() {
        assertTrue(SearchMode.isOn(SearchMode.AUTO))
        assertTrue(SearchMode.isOn("FORCE"))
        assertFalse(SearchMode.isOn(SearchMode.OFF))

        assertEquals(SearchMode.OFF, SearchMode.next(SearchMode.AUTO))
        assertEquals(SearchMode.AUTO, SearchMode.next(SearchMode.OFF))
        assertEquals(SearchMode.AUTO, SearchMode.normalize("FORCE"))
        assertEquals(SearchMode.OFF, SearchMode.normalize(SearchMode.OFF))
    }
}
