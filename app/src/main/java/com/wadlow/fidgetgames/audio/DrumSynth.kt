package com.wadlow.fidgetgames.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

class DrumVoice {
    var active: Boolean = false
    var voiceType: DrumVoiceType = DrumVoiceType.KICK
    var panL: Float = 0.707f
    var panR: Float = 0.707f
    var delaySend: Float = 0f

    private var mixGain: Float = 0f
    private var velocity: Float = 0f
    private var elapsedSamples: Int = 0
    private var attackSamples: Int = 1

    private var phase1: Double = 0.0
    private var startFreqHz: Double = 145.0
    private var endFreqHz: Double = 64.0
    private var pitchEnv: Double = 1.0
    private var pitchDecayMul: Double = 1.0

    private var ampEnv: Double = 1.0
    private var ampDecayMul: Double = 1.0
    private var bodyEnv: Double = 0.0
    private var bodyDecayMul: Double = 1.0
    private var bodyMix: Float = 0f

    private var lpCoeff: Float = 1f
    private var lpState: Float = 0f
    private var bodyLpCoeff: Float = 1f
    private var bodyLpState: Float = 0f
    private val svf = SvfFilter()

    fun startKick(velocity: Float, mixGain: Float, pan: Float, sampleRate: Int) {
        active = true
        voiceType = DrumVoiceType.KICK
        this.velocity = velocity
        this.mixGain = mixGain
        setPan(pan)
        delaySend = 0f
        elapsedSamples = 0
        attackSamples = (0.006 * sampleRate).toInt().coerceAtLeast(1)

        phase1 = 0.0
        startFreqHz = 145.0
        endFreqHz = 64.0
        pitchEnv = 1.0
        pitchDecayMul = exp(-1.0 / (0.032 * sampleRate))
        ampEnv = 1.0
        ampDecayMul = exp(-1.0 / (0.130 * sampleRate))
        lpCoeff = (1.0 - exp(-2.0 * PI * 360.0 / sampleRate)).toFloat()
        lpState = 0f
    }

    fun startBrushSnare(
        velocity: Float,
        mixGain: Float,
        pan: Float,
        delaySend: Float,
        rimAccent: Float,
        sampleRate: Int,
    ) {
        active = true
        voiceType = DrumVoiceType.BRUSH_SNARE
        this.velocity = velocity
        this.mixGain = mixGain
        setPan(pan)
        this.delaySend = delaySend
        elapsedSamples = 0
        attackSamples = (0.024 * sampleRate).toInt().coerceAtLeast(1)

        svf.reset()
        svf.setParams(cutoffHz = 1350f, q = 0.70f, sampleRate = sampleRate)
        lpCoeff = (1.0 - exp(-2.0 * PI * 2100.0 / sampleRate)).toFloat()
        lpState = 0f

        ampEnv = 1.0
        ampDecayMul = exp(-1.0 / (0.135 * sampleRate))

        // Warm wood shell body (155 -> 112 Hz) passed through 420 Hz 1-pole LP
        phase1 = 0.0
        startFreqHz = 155.0
        endFreqHz = 112.0
        pitchEnv = 1.0
        pitchDecayMul = exp(-1.0 / (0.028 * sampleRate))
        bodyEnv = 1.0
        bodyDecayMul = exp(-1.0 / (0.028 * sampleRate))
        bodyMix = 0.24f * rimAccent
        bodyLpCoeff = (1.0 - exp(-2.0 * PI * 420.0 / sampleRate)).toFloat()
        bodyLpState = 0f
    }

    fun startShaker(
        velocity: Float,
        mixGain: Float,
        pan: Float,
        isOffBeatBreath: Boolean,
        bpJitterHz: Float,
        sampleRate: Int,
    ) {
        active = true
        voiceType = DrumVoiceType.SHAKER
        this.velocity = velocity
        this.mixGain = mixGain
        setPan(pan)
        delaySend = 0f
        elapsedSamples = 0
        attackSamples = (0.024 * sampleRate).toInt().coerceAtLeast(1)

        svf.reset()
        svf.setParams(cutoffHz = (1650f + bpJitterHz).coerceIn(1400f, 1900f), q = 0.90f, sampleRate = sampleRate)
        lpCoeff = (1.0 - exp(-2.0 * PI * 2400.0 / sampleRate)).toFloat()
        lpState = 0f

        ampEnv = 1.0
        val decayS = if (isOffBeatBreath) 0.125 else 0.065
        ampDecayMul = exp(-1.0 / (decayS * sampleRate))
    }

    fun startGhostFill(
        velocity: Float,
        mixGain: Float,
        pan: Float,
        delaySend: Float,
        sampleRate: Int,
    ) {
        active = true
        voiceType = DrumVoiceType.GHOST_FILL
        this.velocity = velocity
        this.mixGain = mixGain
        setPan(pan)
        this.delaySend = delaySend
        elapsedSamples = 0
        attackSamples = (0.010 * sampleRate).toInt().coerceAtLeast(1)

        // Warm damped wood/marimba-like body (265 -> 220 Hz, LP 600 Hz) + 25% dark 1,100 Hz brush whisper
        phase1 = 0.0
        startFreqHz = 265.0
        endFreqHz = 220.0
        pitchEnv = 1.0
        pitchDecayMul = exp(-1.0 / (0.032 * sampleRate))
        bodyEnv = 1.0
        bodyDecayMul = exp(-1.0 / (0.032 * sampleRate))
        bodyLpCoeff = (1.0 - exp(-2.0 * PI * 600.0 / sampleRate)).toFloat()
        bodyLpState = 0f

        svf.reset()
        svf.setParams(cutoffHz = 1100f, q = 0.85f, sampleRate = sampleRate)
        lpCoeff = (1.0 - exp(-2.0 * PI * 1800.0 / sampleRate)).toFloat()
        lpState = 0f

        ampEnv = 1.0
        ampDecayMul = exp(-1.0 / (0.040 * sampleRate))
    }

    fun nextSample(sampleRate: Int, rng: XorShift32, voiceLfoGain: Float): Float {
        if (!active) return 0f

        val attackGain = if (elapsedSamples < attackSamples) {
            val p = elapsedSamples.toDouble() / attackSamples.toDouble()
            (0.5 * (1.0 - cos(PI * p))).toFloat()
        } else {
            ampEnv *= ampDecayMul
            1f
        }

        val raw = when (voiceType) {
            DrumVoiceType.KICK -> {
                val freq = endFreqHz + (startFreqHz - endFreqHz) * pitchEnv
                pitchEnv *= pitchDecayMul
                phase1 += TWO_PI * freq / sampleRate
                if (phase1 >= TWO_PI) phase1 -= TWO_PI
                val osc = ((sin(phase1) + 0.22 * sin(2.0 * phase1)) * ampEnv * attackGain).toFloat()
                lpState += lpCoeff * (osc - lpState)
                tanh((lpState * 1.35).toDouble()).toFloat()
            }
            DrumVoiceType.BRUSH_SNARE -> {
                val noise = rng.nextBipolar()
                val bp = svf.processBandPass(noise)
                lpState += lpCoeff * (bp - lpState)
                val brush = lpState * attackGain * ampEnv.toFloat()

                val shellFreq = endFreqHz + (startFreqHz - endFreqHz) * pitchEnv
                pitchEnv *= pitchDecayMul
                phase1 += TWO_PI * shellFreq / sampleRate
                if (phase1 >= TWO_PI) phase1 -= TWO_PI
                val shellRaw = (sin(phase1) * bodyEnv).toFloat() * bodyMix
                bodyEnv *= bodyDecayMul
                bodyLpState += bodyLpCoeff * (shellRaw - bodyLpState)

                brush + bodyLpState
            }
            DrumVoiceType.SHAKER -> {
                val noise = rng.nextBipolar()
                val bp = svf.processBandPass(noise)
                lpState += lpCoeff * (bp - lpState)
                lpState * attackGain * ampEnv.toFloat()
            }
            DrumVoiceType.GHOST_FILL -> {
                val woodFreq = endFreqHz + (startFreqHz - endFreqHz) * pitchEnv
                pitchEnv *= pitchDecayMul
                phase1 += TWO_PI * woodFreq / sampleRate
                if (phase1 >= TWO_PI) phase1 -= TWO_PI
                val woodRaw = (sin(phase1) * bodyEnv * attackGain).toFloat()
                bodyEnv *= bodyDecayMul
                bodyLpState += bodyLpCoeff * (woodRaw - bodyLpState)

                val noise = rng.nextBipolar()
                val bp = svf.processBandPass(noise)
                lpState += lpCoeff * (bp - lpState)
                val brushWhisper = lpState * attackGain * ampEnv.toFloat() * 0.25f

                bodyLpState + brushWhisper
            }
        }

        elapsedSamples++
        if (elapsedSamples >= attackSamples && ampEnv < SILENCE_THRESHOLD) {
            active = false
        }

        return raw * velocity * mixGain * voiceLfoGain
    }

    private fun setPan(pan: Float) {
        val angle = (pan.coerceIn(-1f, 1f) + 1f) * (PI / 4.0)
        panL = cos(angle).toFloat()
        panR = sin(angle).toFloat()
    }

    companion object {
        private const val TWO_PI = 2.0 * PI
        private const val SILENCE_THRESHOLD = 0.0005
    }
}

class DrumSynth(private val sampleRate: Int) {
    private val voices = Array(POOL_SIZE) { DrumVoice() }

    fun trigger(hit: StepHit, style: DrumStyle, rng: XorShift32) {
        val slot = allocateSlot(hit.voiceType)
        style.configureVoice(hit, slot, sampleRate, rng)
    }

    private fun allocateSlot(type: DrumVoiceType): DrumVoice {
        for (i in voices.indices) {
            if (!voices[i].active) return voices[i]
        }
        for (i in voices.indices) {
            if (voices[i].voiceType == type) return voices[i]
        }
        return voices[0]
    }

    fun renderSample(
        rng: XorShift32,
        lfoKick: Float,
        lfoBrush: Float,
        lfoShaker: Float,
        lfoGhost: Float,
        outAccum: FloatArray,
    ) {
        var dryL = 0f
        var dryR = 0f
        var sendL = 0f
        var sendR = 0f

        for (i in voices.indices) {
            val v = voices[i]
            if (!v.active) continue
            val lfo = when (v.voiceType) {
                DrumVoiceType.KICK -> lfoKick
                DrumVoiceType.BRUSH_SNARE -> lfoBrush
                DrumVoiceType.SHAKER -> lfoShaker
                DrumVoiceType.GHOST_FILL -> lfoGhost
            }
            val s = v.nextSample(sampleRate, rng, lfo)
            val l = s * v.panL
            val r = s * v.panR
            dryL += l
            dryR += r
            val send = v.delaySend
            if (send > 0f) {
                sendL += l * send
                sendR += r * send
            }
        }

        outAccum[0] = dryL
        outAccum[1] = dryR
        outAccum[2] = sendL
        outAccum[3] = sendR
    }

    companion object {
        private const val POOL_SIZE = 10
    }
}
