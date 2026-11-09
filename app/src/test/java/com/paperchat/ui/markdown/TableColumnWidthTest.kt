package com.paperchat.ui.markdown

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TableColumnWidthTest {

    @Test
    fun keepsShortColumnAndShrinksLongColumn() {
        assertWidths(
            actual = resolveTableColumnWidths(listOf(80.dp, 400.dp), 320.dp),
            expected = listOf(80.dp, 240.dp),
        )
    }

    @Test
    fun stretchesColumnsProportionallyWhenContentFits() {
        assertWidths(
            actual = resolveTableColumnWidths(listOf(60.dp, 100.dp), 400.dp),
            expected = listOf(150.dp, 250.dp),
        )
    }

    @Test
    fun keepsMinimumWidthsWhenAvailableSpaceIsTooSmall() {
        assertWidths(
            actual = resolveTableColumnWidths(listOf(56.dp, 56.dp, 56.dp), 100.dp),
            expected = listOf(56.dp, 56.dp, 56.dp),
        )
    }

    @Test
    fun sharesOverflowBetweenMediumColumns() {
        assertWidths(
            actual = resolveTableColumnWidths(listOf(100.dp, 100.dp, 60.dp), 220.dp),
            expected = listOf(80.dp, 80.dp, 60.dp),
        )
    }

    @Test
    fun returnsNaturalWidthsWhenAvailableWidthIsUnbounded() {
        val natural = listOf(80.dp, 240.dp)
        assertThat(resolveTableColumnWidths(natural, Dp.Infinity)).isEqualTo(natural)
    }

    private fun assertWidths(actual: List<Dp>, expected: List<Dp>) {
        assertThat(actual).hasSize(expected.size)
        actual.zip(expected).forEach { (value, target) ->
            assertThat(value.value).isWithin(0.01f).of(target.value)
        }
    }
}
