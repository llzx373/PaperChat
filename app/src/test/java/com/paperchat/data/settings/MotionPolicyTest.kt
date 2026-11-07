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
    fun lowRamDeviceCapsMotionAtReduced() {
        assertEquals(
            MotionScale.REDUCED,
            MotionPolicy.effective(
                configured = MotionScale.FULL,
                animatorsEnabled = true,
                lowRamDevice = true,
            ),
        )
    }

    @Test
    fun regularDeviceKeepsConfiguredMotion() {
        assertEquals(
            MotionScale.FULL,
            MotionPolicy.effective(
                configured = MotionScale.FULL,
                animatorsEnabled = true,
                lowRamDevice = false,
            ),
        )
        assertEquals(
            MotionScale.REDUCED,
            MotionPolicy.effective(
                configured = MotionScale.REDUCED,
                animatorsEnabled = true,
                lowRamDevice = false,
            ),
        )
    }
}
