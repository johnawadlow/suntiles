package com.wadlow.fidgetgames.audio

data class LfoSpec(
    val periodSeconds: Double,
    val initialPhase: Double,
    val gateLow: Float,
    val gateHigh: Float,
)

enum class DrumVoiceType {
    KICK,
    BRUSH_SNARE,
    SHAKER,
    GHOST_FILL,
}

class StepHit {
    var voiceType: DrumVoiceType = DrumVoiceType.KICK
    var velocity: Float = 0f
    var pan: Float = 0f
    var accent: Float = 0f
    var delaySend: Float = 0f

    fun set(
        voiceType: DrumVoiceType,
        velocity: Float,
        pan: Float,
        accent: Float = 0f,
        delaySend: Float = 0f,
    ) {
        this.voiceType = voiceType
        this.velocity = velocity
        this.pan = pan
        this.accent = accent
        this.delaySend = delaySend
    }
}

class BassNoteEvent {
    var triggered: Boolean = false
    var frequencyHz: Float = 0f
    var velocity: Float = 0f
    var decayTauSeconds: Double = 0.68

    fun clear() {
        triggered = false
    }

    fun set(frequencyHz: Float, velocity: Float, decayTauSeconds: Double = 0.68) {
        this.triggered = true
        this.frequencyHz = frequencyHz
        this.velocity = velocity
        this.decayTauSeconds = decayTauSeconds
    }
}

interface DrumStyle {
    val id: String
    val displayName: String
    val stepsPerBar: Int
    val swingAmount: Float
    val lfoSpecs: Array<LfoSpec>

    fun fillStepHits(stepInTwoBars: Int, rng: XorShift32, outHits: Array<StepHit>): Int
    fun configureVoice(hit: StepHit, voice: DrumVoice, sampleRate: Int, rng: XorShift32)
}

interface BassStyle {
    val id: String
    val displayName: String
    val lfoSpec: LfoSpec

    fun noteForStep(
        stepInBar: Int,
        currentRootIdx: Int,
        nextRootIdx: Int,
        isTransitionBar: Boolean,
        rng: XorShift32,
        outEvent: BassNoteEvent,
    )

    fun configureVoice(event: BassNoteEvent, voice: BassVoice, sampleRate: Int)
}

class PalmSpringsBrush : DrumStyle {
    override val id: String = "palm_springs_brush"
    override val displayName: String = "Palm Springs Brush"
    override val stepsPerBar: Int = 16
    override val swingAmount: Float = 0.555f

    override val lfoSpecs: Array<LfoSpec> = arrayOf(
        LfoSpec(periodSeconds = 47.3, initialPhase = 0.15, gateLow = 0.30f, gateHigh = 0.72f),
        LfoSpec(periodSeconds = 61.7, initialPhase = 0.35, gateLow = 0.32f, gateHigh = 0.75f),
        LfoSpec(periodSeconds = 37.9, initialPhase = 0.00, gateLow = 0.25f, gateHigh = 0.68f),
        LfoSpec(periodSeconds = 29.3, initialPhase = 0.75, gateLow = 0.52f, gateHigh = 0.88f),
    )

    override fun fillStepHits(stepInTwoBars: Int, rng: XorShift32, outHits: Array<StepHit>): Int {
        var count = 0
        val step = stepInTwoBars and 31
        val stepInBar = step and 15

        // Felt Kick: sparser 2-bar heartbeat (beat 1, lazy beat 3, occasional soft & of 3)
        val kickBaseVel = when (step) {
            0, 16 -> 0.92f
            8 -> if (rng.nextFloat() < 0.65f) 0.78f else 0f
            24 -> if (rng.nextFloat() < 0.45f) 0.76f else 0f
            10, 26 -> if (rng.nextFloat() < 0.25f) 0.66f else 0f
            else -> 0f
        }
        if (kickBaseVel > 0f && count < outHits.size) {
            val humanize = 1f + rng.nextBipolar() * 0.06f
            outHits[count++].set(
                voiceType = DrumVoiceType.KICK,
                velocity = (kickBaseVel * humanize).coerceIn(0.4f, 1.05f),
                pan = 0f,
                delaySend = 0f,
            )
        }

        // Muted Velvet Brush Snare: beats 2 & 4
        if ((stepInBar == 4 || stepInBar == 12) && count < outHits.size) {
            val humanize = 1f + rng.nextBipolar() * 0.04f
            val vel = (if (stepInBar == 12) 0.78f else 0.74f) * humanize
            outHits[count++].set(
                voiceType = DrumVoiceType.BRUSH_SNARE,
                velocity = vel.coerceIn(0.68f, 0.84f),
                pan = -0.12f,
                accent = if (stepInBar == 12) 0.90f else 0.65f,
                delaySend = 0.16f,
            )
        }

        // Lazy Dark Brush Pulse: even 8th notes only, skipping downbeats 35% of the time
        if ((stepInBar and 1) == 0 && count < outHits.size) {
            val isOffBeat = (stepInBar and 3) == 2
            val shouldFire = isOffBeat || rng.nextFloat() >= 0.35f
            if (shouldFire) {
                val baseVel = if (isOffBeat) 0.76f else 0.52f
                val humanize = 1f + rng.nextBipolar() * 0.05f
                outHits[count++].set(
                    voiceType = DrumVoiceType.SHAKER,
                    velocity = baseVel * humanize,
                    pan = 0.18f,
                    accent = if (isOffBeat) 1f else 0f,
                    delaySend = 0f,
                )
            }
        }

        // Soft Muted Wood Ghost Touches: sparse steps (7, 14, 23, 30) at 28-40% probability
        val ghostProb = when (step) {
            7 -> 0.30f
            14 -> 0.38f
            23 -> 0.32f
            30 -> 0.40f
            else -> 0f
        }
        if (ghostProb > 0f && rng.nextFloat() < ghostProb && count < outHits.size) {
            val vel = 0.42f + rng.nextFloat() * 0.20f
            val pan = if (rng.nextFloat() < 0.5f) -0.24f else 0.24f
            outHits[count++].set(
                voiceType = DrumVoiceType.GHOST_FILL,
                velocity = vel,
                pan = pan,
                delaySend = 0.22f,
            )
        }

        return count
    }

    override fun configureVoice(hit: StepHit, voice: DrumVoice, sampleRate: Int, rng: XorShift32) {
        when (hit.voiceType) {
            DrumVoiceType.KICK -> voice.startKick(
                velocity = hit.velocity,
                mixGain = 0.20f,
                pan = hit.pan,
                sampleRate = sampleRate,
            )
            DrumVoiceType.BRUSH_SNARE -> voice.startBrushSnare(
                velocity = hit.velocity,
                mixGain = 0.11f,
                pan = hit.pan,
                delaySend = hit.delaySend,
                rimAccent = hit.accent,
                sampleRate = sampleRate,
            )
            DrumVoiceType.SHAKER -> voice.startShaker(
                velocity = hit.velocity,
                mixGain = 0.050f,
                pan = hit.pan,
                isOffBeatBreath = hit.accent > 0.5f,
                bpJitterHz = rng.nextBipolar() * 180f,
                sampleRate = sampleRate,
            )
            DrumVoiceType.GHOST_FILL -> voice.startGhostFill(
                velocity = hit.velocity,
                mixGain = 0.065f,
                pan = hit.pan,
                delaySend = hit.delaySend,
                sampleRate = sampleRate,
            )
        }
    }
}

class WarmUprightSub : BassStyle {
    override val id: String = "warm_upright_sub"
    override val displayName: String = "Warm Upright Sub"
    override val lfoSpec: LfoSpec =
        LfoSpec(periodSeconds = 73.1, initialPhase = 0.22, gateLow = 0.22f, gateHigh = 0.65f)

    override fun noteForStep(
        stepInBar: Int,
        currentRootIdx: Int,
        nextRootIdx: Int,
        isTransitionBar: Boolean,
        rng: XorShift32,
        outEvent: BassNoteEvent,
    ) {
        outEvent.clear()
        val rootFreq = GrooveEngine.BASS_ROOT_FREQS[currentRootIdx.coerceIn(0, 4)]

        when (stepInBar) {
            0 -> {
                val vel = 0.94f + rng.nextBipolar() * 0.05f
                outEvent.set(frequencyHz = rootFreq, velocity = vel, decayTauSeconds = 0.68)
            }
            10 -> {
                // Soft "& of 3" pickup
                if (rng.nextFloat() < 0.62f) {
                    val fifth = fifthForRoot(currentRootIdx)
                    val vel = 0.60f + rng.nextBipolar() * 0.05f
                    outEvent.set(frequencyHz = fifth, velocity = vel, decayTauSeconds = 0.44)
                }
            }
            12 -> {
                // Beat 4: 1-beat diatonic approach note before root shift, or subtle pickup
                if (isTransitionBar && nextRootIdx != currentRootIdx) {
                    val approachHz = diatonicApproachHz(currentRootIdx, nextRootIdx)
                    val vel = 0.72f + rng.nextBipolar() * 0.04f
                    outEvent.set(frequencyHz = approachHz, velocity = vel, decayTauSeconds = 0.42)
                } else if (rng.nextFloat() < 0.35f) {
                    val vel = 0.56f + rng.nextBipolar() * 0.05f
                    outEvent.set(frequencyHz = rootFreq, velocity = vel, decayTauSeconds = 0.46)
                }
            }
        }
    }

    override fun configureVoice(event: BassNoteEvent, voice: BassVoice, sampleRate: Int) {
        voice.start(
            frequencyHz = event.frequencyHz,
            velocity = event.velocity,
            mixGain = 0.21f,
            decayTauSeconds = event.decayTauSeconds,
            sampleRate = sampleRate,
        )
    }

    private fun fifthForRoot(rootIdx: Int): Float = when (rootIdx) {
        0 -> 130.81f // F2 -> C3
        1 -> 110.00f // D2 -> A2
        2 -> 73.42f  // G2 -> D2
        3 -> 98.00f  // C2 -> G2
        else -> 87.31f // Bb2 -> F2
    }

    private fun diatonicApproachHz(fromRootIdx: Int, toRootIdx: Int): Float {
        val fromHz = GrooveEngine.BASS_ROOT_FREQS[fromRootIdx.coerceIn(0, 4)]
        val toHz = GrooveEngine.BASS_ROOT_FREQS[toRootIdx.coerceIn(0, 4)]
        // Diatonic F Major scale tones in C2..C3 for smooth stepwise approach into target root
        val scale = F_MAJOR_BASS_SCALE
        var targetIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in scale.indices) {
            val d = kotlin.math.abs(scale[i] - toHz)
            if (d < bestDist) {
                bestDist = d
                targetIdx = i
            }
        }
        val approachIdx = if (fromHz < toHz) {
            (targetIdx - 1).coerceAtLeast(0)
        } else {
            (targetIdx + 1).coerceAtMost(scale.lastIndex)
        }
        return scale[approachIdx]
    }

    companion object {
        // C2, D2, E2, F2, G2, A2, Bb2, C3
        private val F_MAJOR_BASS_SCALE = floatArrayOf(
            65.41f, 73.42f, 82.41f, 87.31f, 98.00f, 110.00f, 116.54f, 130.81f,
        )
    }
}
