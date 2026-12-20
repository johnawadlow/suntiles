package com.wadlow.fidgetgames.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

class BassVoice {
    var active: Boolean = false

    private var mixGain: Float = 0.18f
    private var velocity: Float = 0f
    private var elapsedSamples: Int = 0
    private var attackSamples: Int = 1
    private var lpfSweepSamples: Int = 1

    private var phase1: Double = 0.0
    private var phase2: Double = 0.0
    private var phase3: Double = 0.0
    private var thumpPhase: Double = 0.0

    private var phaseInc1: Double = 0.0
    private var phaseInc2: Double = 0.0
    private var phaseInc3: Double = 0.0
    private var thumpPhaseInc: Double = 0.0

    private var env1: Double = 1.0
    private var env2: Double = 1.0
    private var env3: Double = 1.0
    private var thumpEnv: Double = 1.0

    private var decayMul1: Double = 1.0
    private var decayMul2: Double = 1.0
    private var decayMul3: Double = 1.0
    private var thumpDecayMul: Double = 1.0

    private var lpfState: Float = 0f

    private var fadeOutRemaining: Int = 0
    private var fadeOutTotal: Int = 1

    fun start(
        frequencyHz: Float,
        velocity: Float,
        mixGain: Float,
        decayTauSeconds: Double,
        sampleRate: Int,
    ) {
        active = true
        this.velocity = velocity
        this.mixGain = mixGain
        elapsedSamples = 0
        attackSamples = (0.014 * sampleRate).toInt().coerceAtLeast(1)
        lpfSweepSamples = (0.140 * sampleRate).toInt().coerceAtLeast(1)
        fadeOutRemaining = 0

        phase1 = 0.0
        phase2 = 0.0
        phase3 = 0.0
        thumpPhase = 0.0

        val baseInc = TWO_PI * frequencyHz / sampleRate
        phaseInc1 = baseInc
        phaseInc2 = baseInc * 2.0
        phaseInc3 = baseInc * 3.0
        thumpPhaseInc = TWO_PI * 180.0 / sampleRate

        env1 = 1.0
        env2 = 1.0
        env3 = 1.0
        thumpEnv = 1.0

        decayMul1 = exp(-1.0 / (decayTauSeconds * sampleRate))
        decayMul2 = exp(-1.0 / (0.280 * sampleRate))
        decayMul3 = exp(-1.0 / (0.060 * sampleRate))
        thumpDecayMul = exp(-1.0 / (0.008 * sampleRate))

        lpfState = 0f
    }

    fun beginOverlapFade(fadeSamples: Int) {
        if (!active) return
        fadeOutTotal = fadeSamples.coerceAtLeast(1)
        fadeOutRemaining = fadeOutTotal
    }

    fun nextSample(sampleRate: Int, lfoGain: Float): Float {
        if (!active) return 0f

        val osc = (
            sin(phase1) * env1 +
                0.42 * sin(phase2) * env2 +
                0.07 * sin(phase3) * env3 +
                0.035 * sin(thumpPhase) * thumpEnv
            ).toFloat()

        phase1 += phaseInc1
        if (phase1 >= TWO_PI) phase1 -= TWO_PI
        phase2 += phaseInc2
        if (phase2 >= TWO_PI) phase2 -= TWO_PI
        phase3 += phaseInc3
        if (phase3 >= TWO_PI) phase3 -= TWO_PI
        thumpPhase += thumpPhaseInc
        if (thumpPhase >= TWO_PI) thumpPhase -= TWO_PI

        val attackGain = if (elapsedSamples < attackSamples) {
            val p = elapsedSamples.toDouble() / attackSamples.toDouble()
            (0.5 * (1.0 - cos(PI * p))).toFloat()
        } else {
            env1 *= decayMul1
            env2 *= decayMul2
            env3 *= decayMul3
            1f
        }
        thumpEnv *= thumpDecayMul

        val sweep = (elapsedSamples.toFloat() / lpfSweepSamples.toFloat()).coerceIn(0f, 1f)
        val inv = 1f - sweep
        val cutoffHz = 280f + (480f - 280f) * (inv * inv)
        val lpCoeff = (1.0 - exp(-TWO_PI * cutoffHz / sampleRate)).toFloat()
        lpfState += lpCoeff * (osc - lpfState)

        var out = tanh((lpfState * 1.25).toDouble()).toFloat() * attackGain * velocity * mixGain * lfoGain
        elapsedSamples++

        if (fadeOutRemaining > 0) {
            out *= fadeOutRemaining.toFloat() / fadeOutTotal.toFloat()
            fadeOutRemaining--
            if (fadeOutRemaining == 0) {
                active = false
            }
        } else if (elapsedSamples >= attackSamples && env1 < SILENCE_THRESHOLD) {
            active = false
        }

        return out
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
        private const val SILENCE_THRESHOLD = 0.0005
    }
}

class BassSynth(private val sampleRate: Int) {
    private val voices = arrayOf(BassVoice(), BassVoice())
    private var currentVoiceIndex: Int = 0
    private val overlapFadeSamples: Int = (0.015 * sampleRate).toInt().coerceAtLeast(1)

    fun trigger(event: BassNoteEvent, style: BassStyle) {
        if (!event.triggered) return
        val prev = voices[currentVoiceIndex]
        if (prev.active) {
            prev.beginOverlapFade(overlapFadeSamples)
        }
        currentVoiceIndex = 1 - currentVoiceIndex
        style.configureVoice(event, voices[currentVoiceIndex], sampleRate)
    }

    fun renderSample(lfoBass: Float): Float {
        var sum = 0f
        if (voices[0].active) sum += voices[0].nextSample(sampleRate, lfoBass)
        if (voices[1].active) sum += voices[1].nextSample(sampleRate, lfoBass)
        return sum
    }
}
