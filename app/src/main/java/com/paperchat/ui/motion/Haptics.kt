package com.paperchat.ui.motion

import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** 纸感触觉反馈：轻拨、确认两种强度，均走系统 HapticFeedbackConstants。 */
class PaperHaptics internal constructor(private val view: android.view.View) {

    fun tick() {
        view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
    }

    fun confirm() {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }
}

@Composable
fun rememberPaperHaptics(): PaperHaptics {
    val view = LocalView.current
    return remember(view) { PaperHaptics(view) }
}
