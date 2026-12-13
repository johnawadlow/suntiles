package com.wadlow.fidgetgames.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

class FidgetHaptics(private val view: View) {
    fun onSwapCommit() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun onMatchClear() {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(constant)
    }
}
