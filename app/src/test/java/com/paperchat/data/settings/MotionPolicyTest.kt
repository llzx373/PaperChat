package com.paperchat.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionPolicyTest {

    @Test
    fun animatorsDisabledTurnsMotionOff() {
        assertEquals(
            MotionScale.OFF,
            MotionPolicy.effective(
                configured = MotionScale.FULL,
                animatorsEnabled = false,
                lowRamDevice = false,
            ),
        )
    }

    @Test
    fun enabledMotionIsAlwaysReduced() {
        assertEquals(
            MotionScale.REDUCED,
            MotionPolicy.effective(
                configured = MotionScale.FULL,
                animatorsEnabled = true,
                lowRamDevice = true,
            ),
        )
        assertEquals(
            MotionScale.REDUCED,
            MotionPolicy.effective(
                configured = MotionScale.FULL,
                animatorsEnabled = true,
                lowRamDevice = false,
            ),
        )
        assertEquals(
            MotionScale.REDUCED,
            MotionPolicy.effective(
                configured = MotionScale.OFF,
                animatorsEnabled = true,
                lowRamDevice = false,
            ),
        )
    }
}
