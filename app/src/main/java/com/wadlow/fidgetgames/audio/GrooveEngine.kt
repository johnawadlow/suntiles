package com.wadlow.fidgetgames.audio

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class GrooveEngine(
    private val sampleRate: Int,
    private val drumStyle: DrumStyle = PalmSpringsBrush(),
    private val bassStyle: BassStyle = WarmUprightSub(),
    seed: Int = 0x5A17_C391,
) {
    private val rng = XorShift32(seed)
    private val drumSynth = DrumSynth(sampleRate)
    private val bassSynth = BassSynth(sampleRate)

    private val stepHits = Array(MAX_HITS_PER_STEP) { StepHit() }
    private val bassEvent = BassNoteEvent()
    private val drumOut = FloatArray(4) // [dryL, dryR, sendL, sendR]

    // 68 BPM timing with subtle swing (55.5% -> odd 16th delayed +24.3ms)
    private val sixteenthSeconds: Double = 60.0 / (BPM * 4.0)
    private val evenStepSamples: Double = sixteenthSeconds * 2.0 * drumStyle.swingAmount * sampleRate
    private val oddStepSamples: Double = sixteenthSeconds * 2.0 * (1.0 - drumStyle.swingAmount) * sampleRate

    private var samplesUntilNextStep: Double = 0.0
    private var stepInTwoBars: Int = 0
    private var barsInCurrentRoot: Int = 0
    private var targetHoldBars: Int = 4 + rng.nextInt(5)

    // Soft Tile Gravity (4B) bass root state
    private var currentRootIdx: Int = 0 // Start on tonic F2
    private var nextRootIdx: Int = 0
    private var nextRootDecided: Boolean = false
    private val clearedByColor = IntArray(5)

    // 5 Unsynced LFOs: [0: Kick, 1: Brush, 2: Shaker, 3: Ghost, 4: Bass]
    private val lfoSpecs: Array<LfoSpec> = arrayOf(
        drumStyle.lfoSpecs[DrumVoiceType.KICK.ordinal],
        drumStyle.lfoSpecs[DrumVoiceType.BRUSH_SNARE.ordinal],
        drumStyle.lfoSpecs[DrumVoiceType.SHAKER.ordinal],
        drumStyle.lfoSpecs[DrumVoiceType.GHOST_FILL.ordinal],
        bassStyle.lfoSpec,
    )
    private val phaseOffsets = DoubleArray(5)
    private val effectiveLfoGains = FloatArray(5)
    private val pocketFloorLift = FloatArray(4) // Core voices: Kick(0), Brush(1), Shaker(2), Bass(3->index 4)
    private var activeFloorSlot: Int = -1

    private var elapsedSeconds: Double = 0.0
    private var openingGain: Float = 0f

    init {
        initWarmOpeningPhases()
        updateLfoMatrix(0.0)
    }

    private fun initWarmOpeningPhases() {
        for (i in 0 until 5) {
            phaseOffsets[i] = lfoSpecs[i].initialPhase + rng.nextBipolar() * 0.06
        }
        // Guarantee Warm Opening: >= 2 core voices start > 0.65
        var warmCount = 0
        for (coreIdx in CORE_VOICE_INDICES) {
            if (rawLfoGate(coreIdx, 0.0) > 0.65f) warmCount++
        }
        if (warmCount < 2) {
            phaseOffsets[0] = lfoSpecs[0].initialPhase
            phaseOffsets[4] = lfoSpecs[4].initialPhase
        }
    }

    fun recordClearedTiles(colorIndex: Int, count: Int) {
        if (colorIndex in 0 until 5 && count > 0) {
            clearedByColor[colorIndex] += count
        }
    }

    fun currentRootIndex(): Int = currentRootIdx

    fun currentLfoGains(): FloatArray = effectiveLfoGains.copyOf()

    fun renderBlock(
        blockFrames: Int,
        outDryL: FloatArray,
        outDryR: FloatArray,
        outDelaySendL: FloatArray,
        outDelaySendR: FloatArray,
    ) {
        val dtBlock = blockFrames.toDouble() / sampleRate.toDouble()
        updateLfoMatrix(dtBlock)

        val lfoKick = effectiveLfoGains[IDX_KICK]
        val lfoBrush = effectiveLfoGains[IDX_BRUSH]
        val lfoShaker = effectiveLfoGains[IDX_SHAKER]
        val lfoGhost = effectiveLfoGains[IDX_GHOST]
        val lfoBass = effectiveLfoGains[IDX_BASS]
        val openStep = 1f / (WARM_OPENING_FADE_SECONDS * sampleRate).coerceAtLeast(1f)

        for (f in 0 until blockFrames) {
            if (samplesUntilNextStep <= 0.0) {
                triggerCurrentStep()
                val stepDur = if ((stepInTwoBars and 1) == 0) evenStepSamples else oddStepSamples
                samplesUntilNextStep += stepDur
                stepInTwoBars = (stepInTwoBars + 1) and 31
            }
            samplesUntilNextStep -= 1.0

            drumSynth.renderSample(rng, lfoKick, lfoBrush, lfoShaker, lfoGhost, drumOut)
            val bassSample = bassSynth.renderSample(lfoBass)

            if (openingGain < 1f) {
                openingGain = (openingGain + openStep).coerceAtMost(1f)
            }

            outDryL[f] = (drumOut[0] + bassSample * CENTER_PAN) * openingGain
            outDryR[f] = (drumOut[1] + bassSample * CENTER_PAN) * openingGain
            outDelaySendL[f] = drumOut[2] * openingGain
            outDelaySendR[f] = drumOut[3] * openingGain
        }
    }

    private fun triggerCurrentStep() {
        val stepInBar = stepInTwoBars and 15

        if (stepInBar == 0) {
            if (barsInCurrentRoot >= targetHoldBars) {
                currentRootIdx = if (nextRootDecided) nextRootIdx else chooseNextRoot()
                barsInCurrentRoot = 0
                targetHoldBars = 4 + rng.nextInt(5)
                nextRootDecided = false
            }
            barsInCurrentRoot++
            if (barsInCurrentRoot >= targetHoldBars && !nextRootDecided) {
                nextRootIdx = chooseNextRoot()
                nextRootDecided = true
            }
        }

        val isTransitionBar = barsInCurrentRoot >= targetHoldBars && nextRootDecided

        val hitCount = drumStyle.fillStepHits(stepInTwoBars, rng, stepHits)
        for (i in 0 until hitCount) {
            drumSynth.trigger(stepHits[i], drumStyle, rng)
        }

        bassStyle.noteForStep(
            stepInBar = stepInBar,
            currentRootIdx = currentRootIdx,
            nextRootIdx = nextRootIdx,
            isTransitionBar = isTransitionBar,
            rng = rng,
            outEvent = bassEvent,
        )
        if (bassEvent.triggered) {
            bassSynth.trigger(bassEvent, bassStyle)
        }
    }

    internal fun chooseNextRoot(): Int {
        var totalCleared = 0
        var dominantColor = -1
        var maxCleared = 0
        for (c in 0 until 5) {
            val count = clearedByColor[c]
            totalCleared += count
            if (count > maxCleared) {
                maxCleared = count
                dominantColor = c
            }
            clearedByColor[c] = 0
        }

        val w0 = BASE_MARKOV_WEIGHTS[0]
        val w1 = BASE_MARKOV_WEIGHTS[1]
        val w2 = BASE_MARKOV_WEIGHTS[2]
        val w3 = BASE_MARKOV_WEIGHTS[3]
        val w4 = BASE_MARKOV_WEIGHTS[4]

        val gravityRoot = if (totalCleared > 0 && dominantColor >= 0) {
            rootForTileColor(dominantColor)
        } else {
            -1
        }

        val b0 = w0 + if (gravityRoot == 0) SOFT_GRAVITY_BOOST else 0f
        val b1 = w1 + if (gravityRoot == 1) SOFT_GRAVITY_BOOST else 0f
        val b2 = w2 + if (gravityRoot == 2) SOFT_GRAVITY_BOOST else 0f
        val b3 = w3 + if (gravityRoot == 3) SOFT_GRAVITY_BOOST else 0f
        val b4 = w4 + if (gravityRoot == 4) SOFT_GRAVITY_BOOST else 0f
        val total = b0 + b1 + b2 + b3 + b4

        val r = rng.nextFloat() * total
        return when {
            r < b0 -> 0
            r < b0 + b1 -> 1
            r < b0 + b1 + b2 -> 2
            r < b0 + b1 + b2 + b3 -> 3
            else -> 4
        }
    }

    internal fun updateLfoMatrix(dtSeconds: Double) {
        elapsedSeconds += dtSeconds

        for (i in 0 until 5) {
            effectiveLfoGains[i] = rawLfoGate(i, elapsedSeconds)
        }

        // Guardrail 1: Pocket Floor (smooth proactive catch before dipping under 0.35, 3.0s release slew)
        var coreMax = 0f
        for (idx in CORE_VOICE_INDICES) {
            if (effectiveLfoGains[idx] > coreMax) coreMax = effectiveLfoGains[idx]
        }

        if (coreMax < POCKET_FLOOR + POCKET_CUSHION) {
            if (activeFloorSlot < 0) {
                var bestScore = Float.NEGATIVE_INFINITY
                for (slot in CORE_VOICE_INDICES.indices) {
                    val idx = CORE_VOICE_INDICES[slot]
                    val spec = lfoSpecs[idx]
                    val angle = TWO_PI * elapsedSeconds / spec.periodSeconds + TWO_PI * phaseOffsets[idx]
                    val isRising = kotlin.math.cos(angle) >= 0.0
                    val prefBonus = if (idx == IDX_BASS || idx == IDX_SHAKER) 0.12f else 0f
                    val riseBonus = if (isRising) 0.25f else 0f
                    val score = effectiveLfoGains[idx] + prefBonus + riseBonus
                    if (score > bestScore) {
                        bestScore = score
                        activeFloorSlot = slot
                    }
                }
            }
        } else if (coreMax > POCKET_FLOOR + POCKET_RELEASE_HYSTERESIS) {
            activeFloorSlot = -1
        }

        val attackStep = if (dtSeconds > 0.0) (dtSeconds / POCKET_ENGAGE_SLEW_SECONDS).toFloat() else 1f
        val releaseStep = if (dtSeconds > 0.0) (dtSeconds / POCKET_FLOOR_SLEW_SECONDS).toFloat() else 1f

        for (slot in CORE_VOICE_INDICES.indices) {
            val idx = CORE_VOICE_INDICES[slot]
            val targetLift = if (slot == activeFloorSlot) {
                (POCKET_FLOOR - effectiveLfoGains[idx]).coerceAtLeast(0f)
            } else {
                0f
            }
            val cur = pocketFloorLift[slot]
            pocketFloorLift[slot] = if (cur < targetLift) {
                (cur + attackStep).coerceAtMost(targetLift)
            } else {
                (cur - releaseStep).coerceAtLeast(targetLift)
            }
            effectiveLfoGains[idx] = (effectiveLfoGains[idx] + pocketFloorLift[slot]).coerceAtMost(1f)
        }

        // Guardrail 2: Density Trim (if sum(all 5) > 3.2, apply 1/sqrt(sum/3.2) and duck Ghost Fills 30%)
        val sum = effectiveLfoGains[0] + effectiveLfoGains[1] + effectiveLfoGains[2] +
            effectiveLfoGains[3] + effectiveLfoGains[4]
        if (sum > DENSITY_CEILING) {
            val trim = 1f / sqrt(sum / DENSITY_CEILING)
            for (i in 0 until 5) {
                effectiveLfoGains[i] *= trim
            }
            effectiveLfoGains[IDX_GHOST] *= GHOST_DENSITY_DUCK
        }
    }

    private fun rawLfoGate(index: Int, tSeconds: Double): Float {
        val spec = lfoSpecs[index]
        val s = (0.5 + 0.5 * sin(TWO_PI * tSeconds / spec.periodSeconds + TWO_PI * phaseOffsets[index])).toFloat()
        val span = (spec.gateHigh - spec.gateLow).coerceAtLeast(0.001f)
        return smoothstep((s - spec.gateLow) / span)
    }

    companion object {
        const val BPM = 68.0
        const val POCKET_FLOOR = 0.35f
        const val DENSITY_CEILING = 3.2f
        const val SOFT_GRAVITY_BOOST = 0.35f

        private const val TWO_PI = 2.0 * PI
        private const val CENTER_PAN = 0.70710677f
        private const val MAX_HITS_PER_STEP = 6
        private const val WARM_OPENING_FADE_SECONDS = 1.5f
        private const val POCKET_ENGAGE_SLEW_SECONDS = 1.2
        private const val POCKET_FLOOR_SLEW_SECONDS = 3.0
        private const val POCKET_CUSHION = 0.06f
        private const val POCKET_RELEASE_HYSTERESIS = 0.08f
        private const val GHOST_DENSITY_DUCK = 0.70f

        const val IDX_KICK = 0
        const val IDX_BRUSH = 1
        const val IDX_SHAKER = 2
        const val IDX_GHOST = 3
        const val IDX_BASS = 4

        private val CORE_VOICE_INDICES = intArrayOf(IDX_KICK, IDX_BRUSH, IDX_SHAKER, IDX_BASS)

        // Diatonic F Major roots: F2, D2, G2, C2, Bb2
        val BASS_ROOT_FREQS = floatArrayOf(87.31f, 73.42f, 98.00f, 65.41f, 116.54f)
        val BASE_MARKOV_WEIGHTS = floatArrayOf(0.35f, 0.25f, 0.20f, 0.12f, 0.08f)

        fun rootForTileColor(colorIndex: Int): Int = when (colorIndex.mod(5)) {
            0 -> 1 // Cobalt / Dm9 -> D2
            1 -> 2 // Terracotta / Gm9 -> G2
            2 -> 0 // Orchid / Fmaj9 -> F2
            3 -> 0 // Aqua / Am7(11) -> F2 (avoiding A clash)
            else -> 3 // Ochre / C9sus -> C2
        }
    }
}
