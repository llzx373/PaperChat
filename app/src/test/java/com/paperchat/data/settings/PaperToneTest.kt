package com.paperchat.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class PaperToneTest {
    @Test
    fun allPaperBackgroundsAreSupported() {
        PaperTone.all.forEach { tone ->
            assertEquals(tone, PaperTone.normalize(tone))
        }
    }

    @Test
    fun unknownPaperBackgroundFallsBackToMorning() {
        assertEquals(PaperTone.MORNING, PaperTone.normalize("unknown"))
    }
}
