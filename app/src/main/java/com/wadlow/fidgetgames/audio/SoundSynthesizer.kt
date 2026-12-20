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
    drumStyle: DrumStyle = PalmSpringsBrush(),
    bassStyle: BassStyle = WarmUprightSub(),
    grooveSeed: Int = 0x5A17_C391,
) {
    private val voices = Array(MAX_VOICES) { Voice() }
    private var sampleClock: Long = 0L

    internal val grooveEngine = GrooveEngine(
        sampleRate = sampleRate,
        drumStyle = drumStyle,
        bassStyle = bassStyle,
        seed = grooveSeed,
    )

    private val voicingCursor = IntArray(DIATONIC_CHORDS.size)

    // Pre-allocated block scratch buffers for zero-allocation audio rendering
    private val musicDryL = FloatArray(MAX_BLOCK_FRAMES)
    private val musicDryR = FloatArray(MAX_BLOCK_FRAMES)
    private val musicSendL = FloatArray(MAX_BLOCK_FRAMES)
    private val musicSendR = FloatArray(MAX_BLOCK_FRAMES)

    // Shared stereo Floating Ambient tape delay (441.2 ms = 19,456 samples @ 44.1 kHz)
    private val delayLength: Int = (DELAY_TIME_SECONDS * sampleRate).toInt().coerceAtLeast(1)
    private val delayBufferL = FloatArray(delayLength)
    private val delayBufferR = FloatArray(delayLength)
    private var delayIndex: Int = 0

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

    // Master 25 Hz 1-pole DC blocker
    private val dcAlpha: Float = exp(-2.0 * PI * MASTER_DC_CUTOFF_HZ / sampleRate).toFloat()
    private var dcPrevInL: Float = 0f
    private var dcPrevInR: Float = 0f
    private var dcOutL: Float = 0f
    private var dcOutR: Float = 0f

    // Music Bus stereo 2-stage (cascaded 1-pole) 1,900 Hz warm roll-off filter
    private val musicLpCoeff: Float =
        (1.0 - exp(-2.0 * PI * MUSIC_BUS_LP_CUTOFF_HZ / sampleRate)).toFloat()
    private var musicLp1L: Float = 0f
    private var musicLp2L: Float = 0f
    private var musicLp1R: Float = 0f
    private var musicLp2R: Float = 0f

    private var sfxEnabled: Boolean = true
    private var musicEnabled: Boolean = true

    private var sfxGain: Float = 1f
    private var musicGain: Float = 1f
    private var masterGate: Float = 1f

    private val sfxGainStep: Float = 1f / (SFX_RAMP_SECONDS * sampleRate).coerceAtLeast(1f)
    private val musicGainStep: Float = 1f / (MUSIC_RAMP_SECONDS * sampleRate).coerceAtLeast(1f)

    fun setSfxEnabled(enabled: Boolean) {
        sfxEnabled = enabled
    }

    fun isSfxEnabled(): Boolean = sfxEnabled

    fun setMusicEnabled(enabled: Boolean) {
        musicEnabled = enabled
    }

    fun isMusicEnabled(): Boolean = musicEnabled

    fun setMuted(isMuted: Boolean) {
        sfxEnabled = !isMuted
        musicEnabled = !isMuted
    }

    fun isMuted(): Boolean = !sfxEnabled && !musicEnabled

    fun triggerMatchClear(
        colorGroups: List<ColorMatchGroup>,
        cascadeStep: Int,
        avgColNormalized: Float,
        avgRow: Float = 4f,
        strumMs: Int = DEFAULT_STRUM_MS,
    ) {
        if (colorGroups.isEmpty()) return

        for (group in colorGroups) {
            grooveEngine.recordClearedTiles(group.colorIndex, group.matchSize)
        }

        if (!sfxEnabled) return

        val pan = ((avgColNormalized.coerceIn(0f, 1f) * 2f) - 1f) * MAX_PAN
        val panAngle = (pan + 1f) * (PI / 4.0)
        val panL = cos(panAngle).toFloat()
        val panR = sin(panAngle).toFloat()

        val notes = selectVoicedNotes(colorGroups, cascadeStep, avgRow)
        if (notes.isEmpty()) return

        val hasCascadeShimmer = cascadeStep >= 3
        val totalTriggered = notes.size + if (hasCascadeShimmer) 1 else 0
        val perNoteGain = BASE_CHORD_GAIN / sqrt(totalTriggered.toFloat())

        val isCascade = cascadeStep >= 2
        val brightnessMultiplier = if (isCascade) CASCADE_BRIGHTNESS_BOOST else 1f
        val lpfStart = LPF_START_HZ * brightnessMultiplier
        val lpfEnd = LPF_END_HZ * brightnessMultiplier

        val baseStrumSeconds = (strumMs.coerceIn(18, 135)) / 1000f
        val staggerSeconds = if (notes.size <= 5) baseStrumSeconds else baseStrumSeconds * 0.78f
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

        if (hasCascadeShimmer) {
            val shimmerFreq = notes.lastOrNull { it * 2f <= MAX_SHIMMER_FREQ_HZ }?.times(2f)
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

    fun triggerColorRipple(
        colorIndex: Int,
        tileColsNormalized: List<Float>,
        waveDelayMs: Int = 0,
        stepMs: Int = 62,
    ) {
        if (tileColsNormalized.isEmpty()) return

        val safeColor = colorIndex.mod(DIATONIC_CHORDS.size)
        grooveEngine.recordClearedTiles(safeColor, tileColsNormalized.size)

        if (!sfxEnabled) return

        val arpNotes = buildRippleArpeggio(safeColor)
        if (arpNotes.isEmpty()) return

        val clampedStepMs = stepMs.coerceIn(55, 75)
        val waveDelaySamples = ((waveDelayMs.coerceAtLeast(0)) / 1000.0 * sampleRate).toInt()
        val stepSamples = (clampedStepMs / 1000.0 * sampleRate).toInt()

        val tileCount = tileColsNormalized.size
        val noteGain = (BASE_CHORD_GAIN / sqrt(tileCount.coerceIn(4, 14).toFloat())).coerceIn(0.065f, 0.145f)

        // Warm -6 dB low root anchor on tile 0
        val anchorCol = tileColsNormalized[0].coerceIn(0f, 1f)
        val anchorPan = ((anchorCol * 2f) - 1f) * RIPPLE_MAX_PAN
        val anchorAngle = (anchorPan + 1f) * (PI / 4.0)
        val rootFreq = DIATONIC_CHORDS[safeColor][0]
        scheduleVoice(
            NoteSpec(
                frequencyHz = rootFreq,
                gain = noteGain * 0.5f,
                panL = cos(anchorAngle).toFloat(),
                panR = sin(anchorAngle).toFloat(),
                delaySamples = waveDelaySamples,
                lpfStartHz = 1400f,
                lpfEndHz = 520f,
                decayTauSeconds = 0.46,
            )
        )

        val maxNotes = tileCount.coerceAtMost(MAX_RIPPLE_NOTES)
        for (i in 0 until maxNotes) {
            val progress = if (maxNotes > 1) i.toFloat() / (maxNotes - 1).toFloat() else 0f
            val pitchIndex = (progress * (arpNotes.size - 1)).toInt().coerceIn(0, arpNotes.lastIndex)
            val freq = arpNotes[pitchIndex]

            val colNorm = tileColsNormalized[i].coerceIn(0f, 1f)
            val pan = ((colNorm * 2f) - 1f) * RIPPLE_MAX_PAN
            val panAngle = (pan + 1f) * (PI / 4.0)

            // Gently shorten decay (0.42 s -> 0.24 s) as pitch rises
            val pitchNorm = ((freq - RIPPLE_MIN_HZ) / (RIPPLE_MAX_HZ - RIPPLE_MIN_HZ)).coerceIn(0f, 1f)
            val decayTau = 0.42 - 0.18 * pitchNorm

            scheduleVoice(
                NoteSpec(
                    frequencyHz = freq,
                    gain = noteGain,
                    panL = cos(panAngle).toFloat(),
                    panR = sin(panAngle).toFloat(),
                    delaySamples = waveDelaySamples + i * stepSamples,
                    lpfStartHz = RIPPLE_LPF_START_HZ,
                    lpfEndHz = RIPPLE_LPF_END_HZ,
                    decayTauSeconds = decayTau,
                )
            )
        }
    }

    internal fun selectVoicedNotes(
        colorGroups: List<ColorMatchGroup>,
        cascadeStep: Int,
        avgRow: Float,
    ): List<Float> {
        val rawNotes = mutableListOf<Float>()

        for (group in colorGroups) {
            val color = group.colorIndex.mod(DIATONIC_CHORDS.size)
            val chord = chordNotesFor(color, group.matchSize).toMutableList()
            if (chord.isEmpty()) continue

            val modeCount = if (color == 3 || color == 4) 3 else 2
            val mode = voicingCursor[color] % modeCount
            voicingCursor[color] = (voicingCursor[color] + 1) % modeCount

            when (mode) {
                1 -> {
                    // Open Drop-2: +1 octave on 2nd note if <= 880 Hz
                    if (chord.size >= 2 && chord[1] * 2f <= MAX_WARM_FREQ_HZ) {
                        chord[1] = chord[1] * 2f
                    }
                }
                2 -> {
                    // Warm Low-Tuck (Aqua/Ochre): drop top note -1 octave if >= 165 Hz
                    val topIdx = chord.lastIndex
                    if (chord[topIdx] * 0.5f >= MIN_LOW_TUCK_HZ) {
                        chord[topIdx] = chord[topIdx] * 0.5f
                    }
                }
            }

            if (avgRow < 3f) {
                val topIdx = chord.indices.maxByOrNull { chord[it] } ?: -1
                if (topIdx >= 0 && chord[topIdx] * 2f <= MAX_WARM_FREQ_HZ) {
                    chord[topIdx] = chord[topIdx] * 2f
                }
            }

            rawNotes.addAll(chord)
        }

        rawNotes.sort()
        val notes = mutableListOf<Float>()
        for (freq in rawNotes) {
            if (notes.isEmpty() || abs(freq - notes.last()) > 0.5f) {
                notes.add(freq)
            }
        }

        if (cascadeStep == 2 && notes.isNotEmpty()) {
            var lifted = 0
            for (i in notes.lastIndex downTo 0) {
                if (lifted >= 2) break
                if (notes[i] * 2f <= MAX_WARM_FREQ_HZ) {
                    notes[i] = notes[i] * 2f
                    lifted++
                }
            }
            notes.sort()
        }

        return notes
    }

    fun renderInterleavedPcm16(output: ShortArray, frameCount: Int = output.size / 2) {
        var remaining = frameCount
        var frameOffset = 0
        while (remaining > 0) {
            val chunk = if (remaining > MAX_BLOCK_FRAMES) MAX_BLOCK_FRAMES else remaining
            renderBlock(output, frameOffset, chunk)
            frameOffset += chunk
            remaining -= chunk
        }
    }

    private fun renderBlock(output: ShortArray, frameOffset: Int, blockFrames: Int) {
        val targetSfxGain = if (sfxEnabled) 1f else 0f
        val targetMusicGain = if (musicEnabled) 1f else 0f
        val targetMasterGate = if (sfxEnabled || musicEnabled) 1f else 0f

        val runGroove = musicEnabled || musicGain > 0f
        if (runGroove) {
            grooveEngine.renderBlock(blockFrames, musicDryL, musicDryR, musicSendL, musicSendR)
        }

        val attackSamples = (ATTACK_SECONDS * sampleRate).toInt().coerceAtLeast(1)
        val lpfSweepSamples = (LPF_SWEEP_SECONDS * sampleRate).toInt().coerceAtLeast(1)

        for (f in 0 until blockFrames) {
            var sfxDryL = 0f
            var sfxDryR = 0f

            for (i in voices.indices) {
                val voice = voices[i]
                if (!voice.active) continue
                val sample = voice.nextSample(sampleClock, sampleRate, attackSamples, lpfSweepSamples)
                sfxDryL += sample * voice.panL
                sfxDryR += sample * voice.panR
            }

            if (sfxGain < targetSfxGain) {
                sfxGain = (sfxGain + sfxGainStep).coerceAtMost(targetSfxGain)
            } else if (sfxGain > targetSfxGain) {
                sfxGain = (sfxGain - sfxGainStep).coerceAtLeast(targetSfxGain)
            }

            if (musicGain < targetMusicGain) {
                musicGain = (musicGain + musicGainStep).coerceAtMost(targetMusicGain)
            } else if (musicGain > targetMusicGain) {
                musicGain = (musicGain - musicGainStep).coerceAtLeast(targetMusicGain)
            }

            if (masterGate < targetMasterGate) {
                masterGate = (masterGate + sfxGainStep).coerceAtMost(targetMasterGate)
            } else if (masterGate > targetMasterGate) {
                masterGate = (masterGate - sfxGainStep).coerceAtLeast(targetMasterGate)
            }

            val gatedSfxL = sfxDryL * sfxGain
            val gatedSfxR = sfxDryR * sfxGain

            val rawMusicDryL: Float
            val rawMusicDryR: Float
            val gatedMusicSendL: Float
            val gatedMusicSendR: Float
            if (runGroove) {
                rawMusicDryL = musicDryL[f] * musicGain
                rawMusicDryR = musicDryR[f] * musicGain
                gatedMusicSendL = musicSendL[f] * musicGain
                gatedMusicSendR = musicSendR[f] * musicGain
            } else {
                rawMusicDryL = 0f
                rawMusicDryR = 0f
                gatedMusicSendL = 0f
                gatedMusicSendR = 0f
            }

            // 2-stage warm 1,900 Hz roll-off on the entire Music Bus
            musicLp1L += musicLpCoeff * (rawMusicDryL - musicLp1L)
            musicLp2L += musicLpCoeff * (musicLp1L - musicLp2L)
            if (abs(musicLp1L) < DENORMAL_FLOOR) musicLp1L = 0f
            if (abs(musicLp2L) < DENORMAL_FLOOR) musicLp2L = 0f

            musicLp1R += musicLpCoeff * (rawMusicDryR - musicLp1R)
            musicLp2R += musicLpCoeff * (musicLp1R - musicLp2R)
            if (abs(musicLp1R) < DENORMAL_FLOOR) musicLp1R = 0f
            if (abs(musicLp2R) < DENORMAL_FLOOR) musicLp2R = 0f

            val gatedMusicDryL = musicLp2L
            val gatedMusicDryR = musicLp2R

            // Shared stereo tape delay
            val delayedL = delayBufferL[delayIndex]
            val delayedR = delayBufferR[delayIndex]

            fbLpL += delayLpCoeff * (delayedL - fbLpL)
            fbLpR += delayLpCoeff * (delayedR - fbLpR)

            val hpL = delayHpAlpha * (fbHpOutL + fbLpL - fbHpPrevInL)
            fbHpPrevInL = fbLpL
            fbHpOutL = if (abs(hpL) < DENORMAL_FLOOR) 0f else hpL

            val hpR = delayHpAlpha * (fbHpOutR + fbLpR - fbHpPrevInR)
            fbHpPrevInR = fbLpR
            fbHpOutR = if (abs(hpR) < DENORMAL_FLOOR) 0f else hpR

            val delayInputL = gatedSfxL + gatedMusicSendL
            val delayInputR = gatedSfxR + gatedMusicSendR

            delayBufferL[delayIndex] = delayInputL + (fbHpOutL * 0.88f + fbHpOutR * 0.12f) * DELAY_FEEDBACK
            delayBufferR[delayIndex] = delayInputR + (fbHpOutR * 0.88f + fbHpOutL * 0.12f) * DELAY_FEEDBACK
            delayIndex++
            if (delayIndex >= delayLength) delayIndex = 0

            val preDcL = (gatedSfxL + gatedMusicDryL + DELAY_WET_MIX * fbHpOutL) * masterGate
            val preDcR = (gatedSfxR + gatedMusicDryR + DELAY_WET_MIX * fbHpOutR) * masterGate

            // Master 25 Hz 1-pole DC blocker
            val blockedL = dcAlpha * (dcOutL + preDcL - dcPrevInL)
            dcPrevInL = preDcL
            dcOutL = if (abs(blockedL) < DENORMAL_FLOOR) 0f else blockedL

            val blockedR = dcAlpha * (dcOutR + preDcR - dcPrevInR)
            dcPrevInR = preDcR
            dcOutR = if (abs(blockedR) < DENORMAL_FLOOR) 0f else blockedR

            val limitedL = if (masterGate == 0f) 0f else tanh(dcOutL.toDouble()).toFloat()
            val limitedR = if (masterGate == 0f) 0f else tanh(dcOutR.toDouble()).toFloat()

            val outIdx = (frameOffset + f) * 2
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
        const val MAX_VOICES = 32
        private const val MAX_BLOCK_FRAMES = 256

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

        fun buildRippleArpeggio(colorIndex: Int): List<Float> {
            val chord = DIATONIC_CHORDS[colorIndex.mod(DIATONIC_CHORDS.size)]
            val candidates = mutableListOf<Float>()
            for (tone in chord) {
                var f = tone
                while (f * 0.5f >= RIPPLE_MIN_HZ) f *= 0.5f
                while (f <= RIPPLE_MAX_HZ) {
                    if (f >= RIPPLE_MIN_HZ) candidates.add(f)
                    f *= 2f
                }
            }
            candidates.sort()
            val deduped = mutableListOf<Float>()
            for (freq in candidates) {
                if (deduped.isEmpty() || abs(freq - deduped.last()) > 1f) {
                    deduped.add(freq)
                }
            }
            return deduped
        }

        // 441.2 ms = 19,456 samples @ 44.1 kHz
        const val DELAY_TIME_SECONDS = 19456f / 44100f
        const val DELAY_FEEDBACK = 0.44f
        const val DELAY_WET_MIX = 0.30f
        const val DELAY_LP_CUTOFF_HZ = 1400.0
        const val DELAY_HP_CUTOFF_HZ = 90.0
        const val MASTER_DC_CUTOFF_HZ = 25.0
        const val MUSIC_BUS_LP_CUTOFF_HZ = 1900.0

        private const val TWO_PI_D = 2.0 * PI
        private const val ATTACK_SECONDS = 0.010f
        private const val STEAL_FADE_SECONDS = 0.010f
        private const val SFX_RAMP_SECONDS = 0.015f
        private const val MUSIC_RAMP_SECONDS = 0.030f
        private const val LPF_SWEEP_SECONDS = 0.120f
        private const val DEFAULT_STRUM_MS = 85

        private const val FUNDAMENTAL_DECAY_TAU_S = 0.30
        private const val HARM2_DECAY_TAU_S = 0.14
        private const val HARM3_DECAY_TAU_S = 0.032

        private const val HARM2_WEIGHT = 0.22
        private const val HARM3_WEIGHT = 0.06

        private const val LPF_START_HZ = 1450f
        private const val LPF_END_HZ = 520f
        private const val RIPPLE_LPF_START_HZ = 1500f
        private const val RIPPLE_LPF_END_HZ = 560f
        private const val CASCADE_BRIGHTNESS_BOOST = 1.15f
        private const val MAX_WARM_FREQ_HZ = 740f
        private const val MAX_SHIMMER_FREQ_HZ = 820f
        private const val MIN_LOW_TUCK_HZ = 165f

        private const val BASE_CHORD_GAIN = 0.28f
        private const val SHIMMER_RELATIVE_GAIN = 0.45f
        private const val SHIMMER_FALLBACK_G5_HZ = 783.99f
        private const val MAX_PAN = 0.35f
        private const val RIPPLE_MAX_PAN = 0.45f
        private const val RIPPLE_MIN_HZ = 146f
        private const val RIPPLE_MAX_HZ = 880f
        private const val MAX_RIPPLE_NOTES = 22

        private const val VOICE_SILENCE_THRESHOLD = 0.0005
        private const val DENORMAL_FLOOR = 1e-12f
    }
}
