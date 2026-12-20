package com.wadlow.fidgetgames.ui

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View

class HapticsEngine(
    private val context: Context,
    private val view: View,
) {
    @Volatile
    var enabled: Boolean = true

    private val vibrator: Vibrator? = resolveVibrator(context)
    private val hasVibrator: Boolean = vibrator?.hasVibrator() == true
    private val hasAmplitudeControl: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vibrator?.hasAmplitudeControl() == true

    private val supportsTick: Boolean =
        hasVibrator && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            vibrator?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK) == true

    private val supportsLowTick: Boolean =
        hasVibrator && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            vibrator?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK) == true

    private val supportsThud: Boolean =
        hasVibrator && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            vibrator?.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD) == true

    private val touchAttributes: VibrationAttributes? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_TOUCH)
                .build()
        } else {
            null
        }

    fun onTileTapSelect() {
        if (!enabled) return
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsLowTick -> {
                vibrateEffect(
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.30f)
                        .compose()
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsTick -> {
                vibrateEffect(
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.26f)
                        .compose()
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasVibrator -> {
                vibrateOneShot(durationMs = 10L, amplitude = 42)
            }
            else -> view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    fun onSwapCommit() {
        if (!enabled) return
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsTick -> {
                vibrateEffect(
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f)
                        .compose()
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasVibrator -> {
                vibrateOneShot(durationMs = 13L, amplitude = 68)
            }
            else -> view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    fun onInvalidNudge() {
        if (!enabled) return
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsLowTick -> {
                vibrateEffect(
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.26f)
                        .compose()
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsTick -> {
                vibrateEffect(
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.22f)
                        .compose()
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasVibrator -> {
                vibrateOneShot(durationMs = 10L, amplitude = 34)
            }
            else -> view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    fun onMatchClear(cascadeStep: Int) {
        if (!enabled) return
        if (cascadeStep <= 1) {
            playSingleClear()
        } else {
            playCascadeClear(cascadeStep)
        }
    }

    fun onSunburstActivate() {
        if (!enabled) return
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsThud && supportsTick -> {
                vibrateEffect(
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.62f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.48f, 70)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.42f, 55)
                        .compose()
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasVibrator -> {
                val timings = longArrayOf(0L, 22L, 70L, 18L, 55L, 12L)
                val effect = if (hasAmplitudeControl) {
                    VibrationEffect.createWaveform(timings, intArrayOf(0, 108, 0, 84, 0, 72), -1)
                } else {
                    VibrationEffect.createWaveform(timings, -1)
                }
                vibrateEffect(effect)
            }
            else -> view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    private fun playSingleClear() {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsThud -> {
                vibrateEffect(
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.58f)
                        .compose()
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsTick -> {
                vibrateEffect(
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.60f)
                        .compose()
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasVibrator -> {
                vibrateOneShot(durationMs = 20L, amplitude = 88)
            }
            else -> view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    private fun playCascadeClear(cascadeStep: Int) {
        val extraSteps = (cascadeStep - 2).coerceAtLeast(0)
        val primitiveScale = (0.66f + extraSteps * 0.095f).coerceAtMost(0.85f)

        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsThud && supportsTick -> {
                vibrateEffect(
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, primitiveScale)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, primitiveScale, 28)
                        .compose()
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hasVibrator -> {
                val timings = longArrayOf(0L, 16L, 24L, 12L)
                val effect = if (hasAmplitudeControl) {
                    val firstAmp = (95 + extraSteps * 10).coerceAtMost(115)
                    val secondAmp = (115 + extraSteps * 10).coerceAtMost(135)
                    VibrationEffect.createWaveform(timings, intArrayOf(0, firstAmp, 0, secondAmp), -1)
                } else {
                    VibrationEffect.createWaveform(timings, -1)
                }
                vibrateEffect(effect)
            }
            else -> view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val resolvedAmplitude = if (hasAmplitudeControl) amplitude else VibrationEffect.DEFAULT_AMPLITUDE
        vibrateEffect(VibrationEffect.createOneShot(durationMs, resolvedAmplitude))
    }

    private fun vibrateEffect(effect: VibrationEffect) {
        val v = vibrator ?: return
        if (!hasVibrator) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, touchAttributes!!)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!isLegacyHapticFeedbackEnabled()) return
            v.vibrate(effect)
        }
    }

    @Suppress("DEPRECATION")
    private fun isLegacyHapticFeedbackEnabled(): Boolean =
        Settings.System.getInt(
            context.contentResolver,
            Settings.System.HAPTIC_FEEDBACK_ENABLED,
            1,
        ) != 0

    companion object {
        private fun resolveVibrator(context: Context): Vibrator? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
    }
}
