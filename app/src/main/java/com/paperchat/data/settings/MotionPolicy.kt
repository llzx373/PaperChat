package com.paperchat.data.settings

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context

object MotionPolicy {
    fun animatorsEnabled(): Boolean =
        runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)

    fun isLowRamDevice(context: Context): Boolean =
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true

    fun effective(
        configured: Float,
        animatorsEnabled: Boolean,
        lowRamDevice: Boolean,
    ): Float {
        if (!animatorsEnabled) return MotionScale.OFF
        val normalized = MotionScale.normalize(configured)
        return if (lowRamDevice) minOf(normalized, MotionScale.REDUCED) else normalized
    }
}
