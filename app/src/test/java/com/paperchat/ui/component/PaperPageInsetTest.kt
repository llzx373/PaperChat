package com.paperchat.ui.component

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PaperPageInsetTest {
    @Test
    fun phoneWidthKeepsFullPageLayout() {
        assertThat(paperPageInset(411.dp)).isEqualTo(0.dp)
        assertThat(paperPageInset(760.dp)).isEqualTo(0.dp)
    }

    @Test
    fun unfoldedWidthCentersReadableColumn() {
        assertThat(paperPageInset(900.dp)).isEqualTo(70.dp)
        assertThat(paperPageInset(1_200.dp)).isEqualTo(220.dp)
    }
}
