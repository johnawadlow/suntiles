package com.wadlow.fidgetgames.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.tan

class XorShift32(seed: Int = 0x5A17_C391) {
    private var state: Int = if (seed == 0) 0x5A17_C391 else seed

    fun nextInt(): Int {
        var x = state
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        state = x
        return x
    }

    fun nextFloat(): Float = ((nextInt() ushr 8).toFloat()) * (1f / 16777216f)

    fun nextBipolar(): Float = nextFloat() * 2f - 1f

    fun nextInt(bound: Int): Int {
        if (bound <= 1) return 0
        return (nextInt() and 0x7FFF_FFFF) % bound
    }
}

class SvfFilter {
    private var a1: Float = 0f
    private var a2: Float = 0f
    private var a3: Float = 0f
    private var k: Float = 1f
    private var ic1eq: Float = 0f
    private var ic2eq: Float = 0f

    fun reset() {
        ic1eq = 0f
        ic2eq = 0f
    }

    fun setParams(cutoffHz: Float, q: Float, sampleRate: Int) {
        val clampedHz = cutoffHz.coerceIn(20f, sampleRate * 0.45f)
        val clampedQ = q.coerceAtLeast(0.5f)
        val g = tan(PI * clampedHz / sampleRate).toFloat()
        k = 1f / clampedQ
        a1 = 1f / (1f + g * (g + k))
        a2 = g * a1
        a3 = g * a2
    }

    fun processBandPass(input: Float): Float {
        val v3 = input - ic2eq
        val v1 = a1 * ic1eq + a2 * v3
        val v2 = ic2eq + a2 * ic1eq + a3 * v3
        ic1eq = flushDenormal(2f * v1 - ic1eq)
        ic2eq = flushDenormal(2f * v2 - ic2eq)
        return v1 * k
    }

    private fun flushDenormal(x: Float): Float = if (abs(x) < 1e-12f) 0f else x
}

internal fun smoothstep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
