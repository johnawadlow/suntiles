package com.wadlow.fidgetgames.audio

import com.wadlow.fidgetgames.game.ColorMatchGroup
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

internal data class NoteSpec(
    val frequencyHz: Float,
    val gain: Float,
    val panL: Float,
    val panR: Float,
    val delaySamples: Int,
    val lpfStartHz: Float,
    val lpfEndHz: Float,
    val decayTauSeconds: Double,
)

class SoundSynthesizer(
    val sampleRate: Int = SAMPLE_RATE,
) {
    private val voices = Array(MAX_VOICES) { Voice() }
    private var sampleClock: Long = 0L

    private val delayLength: Int = (DELAY_TIME_SECONDS * sampleRate).toInt().coerceAtLeast(1)
    private val delayBufferL = FloatArray(delayLength)
    private val delayBufferR = FloatArray(delayLength)
    private var delayIndex: Int = 0

    // 1-pole LP darkening filter (~1,400 Hz) + ~90 Hz DC/rumble blocker inside the feedback loop
    private val delayLpCoeff: Float =
        (1.0 - exp(-2.0 * PI * DELAY_LP_CUTOFF_HZ / sampleRate)).toFloat()
    private val delayHpAlpha: Float =
        exp(-2.0 * PI * DELAY_HP_CUTOFF_HZ / sampleRate).toFloat()

    private var fbLpL: Float = 0f
    private var fbLpR: Float = 0f
    private var fbHpPrevInL: Float = 0f
    private var fbHpPrevInR: Float = 0f
    private var fbHpOutL: Float = 0f
    private var fbHpOutR: Float = 0f

    private var muted: Boolean = false
    private var masterGain: Float = 1f
    private val masterGainStep: Float = 1f / (MUTE_RAMP_SECONDS * sampleRate).coerceAtLeast(1f)

    fun setMuted(isMuted: Boolean) {
        muted = isMuted
    }

    fun isMuted(): Boolean = muted

    fun triggerMatchClear(
        colorGroups: List<ColorMatchGroup>,
        cascadeStep: Int,
        avgColNormalized: Float,
    ) {
        if (muted || colorGroups.isEmpty()) return

        val pan = ((avgColNormalized.coerceIn(0f, 1f) * 2f) - 1f) * MAX_PAN
        val panAngle = (pan + 1f) * (PI / 4.0)
        val panL = cos(panAngle).toFloat()
        val panR = sin(panAngle).toFloat()

        // Collect all selected diatonic F Major chord tones, deduplicating shared pitches on multi-color clears
        val rawNotes = mutableListOf<Float>()
        for (group in colorGroups) {
            rawNotes.addAll(chordNotesFor(group.colorIndex, group.matchSize))
        }
        rawNotes.sort()
        val notes = mutableListOf<Float>()
        for (freq in rawNotes) {
            if (notes.isEmpty() || abs(freq - notes.last()) > 0.5f) {
                notes.add(freq)
            }
        }
        if (notes.isEmpty()) return

        val hasCascadeShimmer = cascadeStep >= 3
        val totalTriggered = notes.size + if (hasCascadeShimmer) 1 else 0
        val perNoteGain = BASE_CHORD_GAIN / sqrt(totalTriggered.toFloat())

        val isCascade = cascadeStep >= 2
        val brightnessMultiplier = if (isCascade) CASCADE_BRIGHTNESS_BOOST else 1f
        val lpfStart = LPF_START_HZ * brightnessMultiplier
        val lpfEnd = LPF_END_HZ * brightnessMultiplier

        // 28ms Rhodes roll on single-chord clears; gently tightened if multi-color clears exceed 5 notes
        val staggerSeconds = if (notes.size <= 5) STRUM_STAGGER_SECONDS else MULTI_STRUM_STAGGER_SECONDS
        val strumStepSamples = (staggerSeconds * sampleRate).toInt()

        for (index in notes.indices) {
            scheduleVoice(
                NoteSpec(
                    frequencyHz = notes[index],
                    gain = perNoteGain,
                    panL = panL,
                    panR = panR,
                    delaySamples = index * strumStepSamples,
                    lpfStartHz = lpfStart,
                    lpfEndHz = lpfEnd,
                    decayTauSeconds = FUNDAMENTAL_DECAY_TAU_S,
                )
            )
        }

        // Cascade step 3+: whisper upper-octave shimmer on top chord note (kept warm under ~900 Hz)
        if (hasCascadeShimmer) {
            val shimmerFreq = notes.lastOrNull { it * 2f <= MAX_WARM_FREQ_HZ }?.times(2f)
                ?: SHIMMER_FALLBACK_G5_HZ
            val shimmerDelay = notes.size * strumStepSamples + (0.030f * sampleRate).toInt()
            scheduleVoice(
                NoteSpec(
                    frequencyHz = shimmerFreq,
                    gain = perNoteGain * SHIMMER_RELATIVE_GAIN,
                    panL = panL,
                    panR = panR,
                    delaySamples = shimmerDelay,
                    lpfStartHz = 1350f,
                    lpfEndHz = 600f,
                    decayTauSeconds = 0.34,
                )
            )
        }
    }

    fun renderInterleavedPcm16(output: ShortArray, frameCount: Int = output.size / 2) {
        val targetMasterGain = if (muted) 0f else 1f
        val attackSamples = (ATTACK_SECONDS * sampleRate).toInt().coerceAtLeast(1)
        val lpfSweepSamples = (LPF_SWEEP_SECONDS * sampleRate).toInt().coerceAtLeast(1)

        for (frame in 0 until frameCount) {
            var dryL = 0f
            var dryR = 0f

            for (i in voices.indices) {
                val voice = voices[i]
                if (!voice.active) continue
                val sample = voice.nextSample(sampleClock, sampleRate, attackSamples, lpfSweepSamples)
                dryL += sample * voice.panL
                dryR += sample * voice.panR
            }

            // Read tape delay buffer
            val delayedL = delayBufferL[delayIndex]
            val delayedR = delayBufferR[delayIndex]

            // 1-pole low-pass darkening filter inside feedback loop
            fbLpL += delayLpCoeff * (delayedL - fbLpL)
            fbLpR += delayLpCoeff * (delayedR - fbLpR)

            // 1-pole ~90 Hz DC/rumble blocker inside feedback loop
            val hpL = delayHpAlpha * (fbHpOutL + fbLpL - fbHpPrevInL)
            fbHpPrevInL = fbLpL
            fbHpOutL = if (abs(hpL) < DENORMAL_FLOOR) 0f else hpL

            val hpR = delayHpAlpha * (fbHpOutR + fbLpR - fbHpPrevInR)
            fbHpPrevInR = fbLpR
            fbHpOutR = if (abs(hpR) < DENORMAL_FLOOR) 0f else hpR

            // Write dry + softly cross-fed darkened feedback back to tape loop
            delayBufferL[delayIndex] = dryL + (fbHpOutL * 0.88f + fbHpOutR * 0.12f) * DELAY_FEEDBACK
            delayBufferR[delayIndex] = dryR + (fbHpOutR * 0.88f + fbHpOutL * 0.12f) * DELAY_FEEDBACK
            delayIndex++
            if (delayIndex >= delayLength) delayIndex = 0

            val mixL = dryL + DELAY_WET_MIX * fbHpOutL
            val mixR = dryR + DELAY_WET_MIX * fbHpOutR

            if (masterGain < targetMasterGain) {
                masterGain = (masterGain + masterGainStep).coerceAtMost(targetMasterGain)
            } else if (masterGain > targetMasterGain) {
                masterGain = (masterGain - masterGainStep).coerceAtLeast(targetMasterGain)
            }

            val limitedL = tanh((mixL * masterGain).toDouble()).toFloat()
            val limitedR = tanh((mixR * masterGain).toDouble()).toFloat()

            val outIdx = frame * 2
            output[outIdx] = (limitedL * 32767f).toInt().coerceIn(-32767, 32767).toShort()
            output[outIdx + 1] = (limitedR * 32767f).toInt().coerceIn(-32767, 32767).toShort()
            sampleClock++
        }
    }

    fun activeVoiceCount(): Int = voices.count { it.active }

    private fun scheduleVoice(spec: NoteSpec) {
        val freeVoice = voices.firstOrNull { !it.active }
        if (freeVoice != null) {
            freeVoice.start(spec, sampleClock, sampleRate)
            return
        }

        // Oldest voice-steal with click-free 10ms fade-out before starting the new note
        val stealCandidate = voices.filter { it.pendingSpec == null }.minByOrNull { it.startedAtSample }
            ?: voices.minBy { it.startedAtSample }
        val stealFadeSamples = (STEAL_FADE_SECONDS * sampleRate).toInt().coerceAtLeast(1)
        stealCandidate.beginSteal(spec, stealFadeSamples)
    }

    private class Voice {
        var active: Boolean = false
        var startedAtSample: Long = 0L
        var panL: Float = 0.707f
        var panR: Float = 0.707f
        var pendingSpec: NoteSpec? = null

        private var phase1: Double = 0.0
        private var phase2: Double = 0.0
        private var phase3: Double = 0.0
        private var phaseInc1: Double = 0.0
        private var phaseInc2: Double = 0.0
        private var phaseInc3: Double = 0.0

        private var gain: Float = 0f
        private var delayRemaining: Int = 0
        private var elapsedSamples: Int = 0

        private var env1: Double = 1.0
        private var env2: Double = 1.0
        private var env3: Double = 1.0
        private var decayMul1: Double = 1.0
        private var decayMul2: Double = 1.0
        private var decayMul3: Double = 1.0

        private var lpfStartHz: Float = LPF_START_HZ
        private var lpfEndHz: Float = LPF_END_HZ
        private var lpfState: Float = 0f

        private var stealFadeRemaining: Int = 0
        private var stealFadeTotal: Int = 1

        fun start(spec: NoteSpec, nowSample: Long, sampleRate: Int) {
            active = true
            startedAtSample = nowSample
            pendingSpec = null
            stealFadeRemaining = 0

            panL = spec.panL
            panR = spec.panR
            gain = spec.gain
            delayRemaining = spec.delaySamples
            elapsedSamples = 0

            phase1 = 0.0
            phase2 = 0.0
            phase3 = 0.0
            val baseInc = 2.0 * PI * spec.frequencyHz / sampleRate
            phaseInc1 = baseInc
            phaseInc2 = baseInc * 2.0
            phaseInc3 = baseInc * 3.0

            env1 = 1.0
            env2 = 1.0
            env3 = 1.0
            decayMul1 = exp(-1.0 / (spec.decayTauSeconds * sampleRate))
            decayMul2 = exp(-1.0 / (HARM2_DECAY_TAU_S * sampleRate))
            decayMul3 = exp(-1.0 / (HARM3_DECAY_TAU_S * sampleRate))

            lpfStartHz = spec.lpfStartHz
            lpfEndHz = spec.lpfEndHz
            lpfState = 0f
        }

        fun beginSteal(nextSpec: NoteSpec, fadeSamples: Int) {
            pendingSpec = nextSpec
            if (stealFadeRemaining <= 0) {
                stealFadeTotal = fadeSamples
                stealFadeRemaining = fadeSamples
            }
        }

        fun nextSample(
            nowSample: Long,
            sampleRate: Int,
            attackSamples: Int,
            lpfSweepSamples: Int,
        ): Float {
            if (delayRemaining > 0) {
                delayRemaining--
                if (stealFadeRemaining > 0) {
                    val next = pendingSpec
                    if (next != null) {
                        start(next, nowSample, sampleRate)
                    }
                }
                return 0f
            }

            val rawOsc = (
                sin(phase1) * env1 +
                    HARM2_WEIGHT * sin(phase2) * env2 +
                    HARM3_WEIGHT * sin(phase3) * env3
                ).toFloat()

            phase1 += phaseInc1
            if (phase1 >= TWO_PI_D) phase1 -= TWO_PI_D
            phase2 += phaseInc2
            if (phase2 >= TWO_PI_D) phase2 -= TWO_PI_D
            phase3 += phaseInc3
            if (phase3 >= TWO_PI_D) phase3 -= TWO_PI_D

            val attackGain = if (elapsedSamples < attackSamples) {
                val progress = elapsedSamples.toDouble() / attackSamples.toDouble()
                (0.5 * (1.0 - cos(PI * progress))).toFloat()
            } else {
                env1 *= decayMul1
                env2 *= decayMul2
                env3 *= decayMul3
                1f
            }

            // 1-pole low-pass filter sweeping ~1800 Hz -> ~650 Hz over 120ms
            val sweepProgress = (elapsedSamples.toFloat() / lpfSweepSamples.toFloat()).coerceIn(0f, 1f)
            val curved = 1f - sweepProgress
            val cutoffHz = lpfEndHz + (lpfStartHz - lpfEndHz) * (curved * curved)
            val lpCoeff = (1.0 - exp(-2.0 * PI * cutoffHz / sampleRate)).toFloat()
            lpfState += lpCoeff * (rawOsc - lpfState)

            var out = lpfState * attackGain * gain
            elapsedSamples++

            if (stealFadeRemaining > 0) {
                val fadeScale = stealFadeRemaining.toFloat() / stealFadeTotal.toFloat()
                out *= fadeScale
                stealFadeRemaining--
                if (stealFadeRemaining == 0) {
                    val next = pendingSpec
                    if (next != null) {
                        start(next, nowSample, sampleRate)
                    } else {
                        active = false
                    }
                }
            } else if (elapsedSamples >= attackSamples && env1 < VOICE_SILENCE_THRESHOLD) {
                active = false
            }

            return out
        }
    }

    companion object {
        const val SAMPLE_RATE = 44100
        const val MAX_VOICES = 24

        // Five diatonic F Major jazz chords ordered [shell 3: root, 3rd/4th, 7th] + [4th: 9th/11th] + [5th: 5th]
        val DIATONIC_CHORDS: Array<FloatArray> = arrayOf(
            // 0 (Deep Pool Cobalt) -> Dm9: D3, F3, C4 | + E4 (9th) | + A4 (5th)
            floatArrayOf(146.83f, 174.61f, 261.63f, 329.63f, 440.00f),
            // 1 (Desert Terracotta) -> Gm9: G3, Bb3, F4 | + A4 (9th) | + D5 (5th)
            floatArrayOf(196.00f, 233.08f, 349.23f, 440.00f, 587.33f),
            // 2 (Desert Orchid) -> Fmaj9: F3, A3, E4 | + G4 (9th) | + C5 (5th)
            floatArrayOf(174.61f, 220.00f, 329.63f, 392.00f, 523.25f),
            // 3 (Poolside Aqua) -> Am7(11): A3, C4, G4 | + D5 (11th) | + E5 (5th)
            floatArrayOf(220.00f, 261.63f, 392.00f, 587.33f, 659.25f),
            // 4 (Sunbaked Ochre) -> C9sus: C4, F4, Bb4 | + D5 (9th) | + G4 (5th)
            floatArrayOf(261.63f, 349.23f, 466.16f, 587.33f, 392.00f),
        )

        fun noteCountForMatchSize(matchSize: Int): Int = when {
            matchSize <= 3 -> 3
            matchSize == 4 -> 4
            else -> 5
        }

        fun chordNotesFor(colorIndex: Int, matchSize: Int): List<Float> {
            val chord = DIATONIC_CHORDS[colorIndex.mod(DIATONIC_CHORDS.size)]
            val count = noteCountForMatchSize(matchSize)
            return chord.take(count).sorted()
        }

        const val DELAY_TIME_SECONDS = 0.440f
        const val DELAY_FEEDBACK = 0.44f
        const val DELAY_WET_MIX = 0.30f
        const val DELAY_LP_CUTOFF_HZ = 1400.0
        const val DELAY_HP_CUTOFF_HZ = 90.0

        private const val TWO_PI_D = 2.0 * PI
        private const val ATTACK_SECONDS = 0.010f
        private const val STEAL_FADE_SECONDS = 0.010f
        private const val MUTE_RAMP_SECONDS = 0.015f
        private const val LPF_SWEEP_SECONDS = 0.120f
        private const val STRUM_STAGGER_SECONDS = 0.028f
        private const val MULTI_STRUM_STAGGER_SECONDS = 0.022f

        private const val FUNDAMENTAL_DECAY_TAU_S = 0.30
        private const val HARM2_DECAY_TAU_S = 0.14
        private const val HARM3_DECAY_TAU_S = 0.032

        private const val HARM2_WEIGHT = 0.22
        private const val HARM3_WEIGHT = 0.06

        private const val LPF_START_HZ = 1800f
        private const val LPF_END_HZ = 650f
        private const val CASCADE_BRIGHTNESS_BOOST = 1.15f
        private const val MAX_WARM_FREQ_HZ = 880f

        private const val BASE_CHORD_GAIN = 0.28f
        private const val SHIMMER_RELATIVE_GAIN = 0.45f
        private const val SHIMMER_FALLBACK_G5_HZ = 783.99f
        private const val MAX_PAN = 0.35f

        private const val VOICE_SILENCE_THRESHOLD = 0.0005
        private const val DENORMAL_FLOOR = 1e-12f
    }
}
