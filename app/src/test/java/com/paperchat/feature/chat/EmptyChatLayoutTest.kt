package com.paperchat.feature.chat

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EmptyChatLayoutTest {
    @Test
    fun largeEmptySpaceMovesComposerTowardBottom() {
        val spacing = emptyComposerSpacing(
            availableHeight = 800.dp,
            topInset = 80.dp,
            headerHeight = 300.dp,
            composerHeight = 90.dp,
        )

        assertThat(spacing).isEqualTo(312.dp)
    }

    @Test
    fun keyboardOrSmallScreenCollapsesExtraSpacing() {
        val spacing = emptyComposerSpacing(
            availableHeight = 420.dp,
            topInset = 80.dp,
            headerHeight = 300.dp,
            composerHeight = 90.dp,
        )

        assertThat(spacing).isEqualTo(0.dp)
    }

    @Test
    fun initialMeasurementsDoNotCreateTemporarySpacing() {
        assertThat(emptyComposerSpacing(800.dp, 80.dp, 0.dp, 90.dp)).isEqualTo(0.dp)
        assertThat(emptyComposerSpacing(800.dp, 80.dp, 300.dp, 0.dp)).isEqualTo(0.dp)
    }
}
