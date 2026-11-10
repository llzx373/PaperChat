package com.paperchat.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class PageTransitionStyleTest {
    @Test
    fun missingAndUnknownValuesFallBackToFade() {
        assertEquals(PageTransitionStyle.FADE, PageTransitionStyle.fromId(null))
        assertEquals(PageTransitionStyle.FADE, PageTransitionStyle.fromId(""))
        assertEquals(PageTransitionStyle.FADE, PageTransitionStyle.fromId("unknown"))
    }

    @Test
    fun everyStyleRoundTripsThroughId() {
        PageTransitionStyle.entries.forEach { style ->
            assertEquals(style, PageTransitionStyle.fromId(style.id))
        }
    }
}
