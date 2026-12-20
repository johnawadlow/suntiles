package com.wadlow.fidgetgames

import com.wadlow.fidgetgames.audio.DrumVoiceType
import com.wadlow.fidgetgames.audio.GrooveEngine
import com.wadlow.fidgetgames.audio.PalmSpringsBrush
import com.wadlow.fidgetgames.audio.SoundSynthesizer
import com.wadlow.fidgetgames.audio.StepHit
import com.wadlow.fidgetgames.audio.XorShift32
import com.wadlow.fidgetgames.game.ColorMatchGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class SoundSynthesizerTest {

    private fun rms(samples: ShortArray, channel: Int, startFrame: Int, frameCount: Int): Double {
        var sumSq = 0.0
        for (f in startFrame until (startFrame + frameCount)) {
            val s = samples[f * 2 + channel].toDouble() / 32767.0
            sumSq += s * s
        }
        return sqrt(sumSq / frameCount)
    }

    private fun sfxOnlySynth(): SoundSynthesizer = SoundSynthesizer().apply {
        setMusicEnabled(false)
        // Drain the 30ms music ramp so SFX tests measure pure SFX bus
        val drainFrames = (0.040 * SoundSynthesizer.SAMPLE_RATE).toInt()
        renderInterleavedPcm16(ShortArray(drainFrames * 2), drainFrames)
    }

    @Test
    fun chordVoicingsMapMatchSizeToThreeFourAndFiveSortedNotes() {
        for (color in 0 until 5) {
            val shell = SoundSynthesizer.chordNotesFor(color, matchSize = 3)
            val ninth = SoundSynthesizer.chordNotesFor(color, matchSize = 4)
            val full = SoundSynthesizer.chordNotesFor(color, matchSize = 5)
            val oversize = SoundSynthesizer.chordNotesFor(color, matchSize = 7)

            assertEquals(3, shell.size)
            assertEquals(4, ninth.size)
            assertEquals(5, full.size)
            assertEquals(full, oversize)

            assertEquals("Shell chord must be sorted low-to-high", shell.sorted(), shell)
            assertEquals("4-note chord must be sorted low-to-high", ninth.sorted(), ninth)
            assertEquals("5-note chord must be sorted low-to-high", full.sorted(), full)
            assertTrue("All chord tones stay in warm phone-speaker register", full.all { it in 140f..700f })
        }

        assertEquals(
            listOf(261.63f, 349.23f, 392.00f, 466.16f, 587.33f),
            SoundSynthesizer.chordNotesFor(4, matchSize = 5),
        )
    }

    @Test
    fun matchSizeAllocatesExpectedVoiceCountAndPansStereo() {
        val leftSynth = sfxOnlySynth()
        leftSynth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 2, matchSize = 3)),
            cascadeStep = 1,
            avgColNormalized = 0f,
        )
        assertEquals(3, leftSynth.activeVoiceCount())

        val fiveMatchSynth = sfxOnlySynth()
        fiveMatchSynth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 0, matchSize = 5)),
            cascadeStep = 1,
            avgColNormalized = 0.5f,
        )
        assertEquals(5, fiveMatchSynth.activeVoiceCount())

        val cascadeSynth = sfxOnlySynth()
        cascadeSynth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 1, matchSize = 4)),
            cascadeStep = 3,
            avgColNormalized = 0.5f,
        )
        assertEquals(5, cascadeSynth.activeVoiceCount())

        val frames = SoundSynthesizer.SAMPLE_RATE / 5
        val leftBuf = ShortArray(frames * 2)
        leftSynth.renderInterleavedPcm16(leftBuf, frames)
        val leftL = rms(leftBuf, channel = 0, startFrame = 0, frameCount = frames)
        val leftR = rms(leftBuf, channel = 1, startFrame = 0, frameCount = frames)
        assertTrue("Expected audible left signal, got $leftL", leftL > 0.02)
        assertTrue("Expected left-panned clear louder on L ($leftL) than R ($leftR)", leftL > leftR)

        val rightSynth = sfxOnlySynth()
        rightSynth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 2, matchSize = 3)),
            cascadeStep = 1,
            avgColNormalized = 1f,
        )
        val rightBuf = ShortArray(frames * 2)
        rightSynth.renderInterleavedPcm16(rightBuf, frames)
        val rightL = rms(rightBuf, channel = 0, startFrame = 0, frameCount = frames)
        val rightR = rms(rightBuf, channel = 1, startFrame = 0, frameCount = frames)
        assertTrue("Expected right-panned clear louder on R ($rightR) than L ($rightL)", rightR > rightL)
    }

    @Test
    fun floatingTapeDelayEchoesAndDecaysStably() {
        val synth = sfxOnlySynth()
        synth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 2, matchSize = 4)),
            cascadeStep = 1,
            avgColNormalized = 0.5f,
        )

        val totalFrames = SoundSynthesizer.SAMPLE_RATE * 4
        val pcm = ShortArray(totalFrames * 2)
        synth.renderInterleavedPcm16(pcm, totalFrames)

        val windowFrames = SoundSynthesizer.SAMPLE_RATE / 10
        val initialRms = rms(pcm, channel = 0, startFrame = 441, frameCount = windowFrames)
        val echoRms = rms(pcm, channel = 0, startFrame = (0.48 * SoundSynthesizer.SAMPLE_RATE).toInt(), frameCount = windowFrames)
        val lateTailRms = rms(pcm, channel = 0, startFrame = (3.5 * SoundSynthesizer.SAMPLE_RATE).toInt(), frameCount = windowFrames)

        assertTrue("Initial chord should be audible ($initialRms)", initialRms > 0.02)
        assertTrue("441ms tape delay region should carry audible warmth ($echoRms)", echoRms > 0.005)
        assertTrue("Tape delay must decay stably over time ($lateTailRms < $echoRms)", lateTailRms < echoRms * 0.25)
    }

    @Test
    fun heavyMultiChordCascadeRespects32VoicePolyphonyAndSoftLimitsCleanly() {
        assertEquals(32, SoundSynthesizer.MAX_VOICES)
        val synth = SoundSynthesizer()
        val blockFrames = 256
        val block = ShortArray(blockFrames * 2)

        var maxAbsSample = 0
        repeat(8) { step ->
            synth.triggerMatchClear(
                colorGroups = listOf(
                    ColorMatchGroup(colorIndex = step % 5, matchSize = 5),
                    ColorMatchGroup(colorIndex = (step + 2) % 5, matchSize = 4),
                ),
                cascadeStep = step + 1,
                avgColNormalized = (step % 5) / 4f,
            )
            assertTrue(
                "Active voices must never exceed ${SoundSynthesizer.MAX_VOICES}",
                synth.activeVoiceCount() <= SoundSynthesizer.MAX_VOICES,
            )
            repeat(6) {
                synth.renderInterleavedPcm16(block, blockFrames)
                for (s in block) {
                    val mag = abs(s.toInt())
                    if (mag > maxAbsSample) maxAbsSample = mag
                }
            }
        }

        assertTrue("Expected rich non-zero output under dense chord cascades", maxAbsSample > 4000)
        assertTrue("tanh soft limiter must keep PCM within 16-bit bounds", maxAbsSample <= 32767)
    }

    @Test
    fun muteRampsToCompleteSilenceAndIgnoresNewTriggers() {
        val synth = SoundSynthesizer()
        synth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 3, matchSize = 5)),
            cascadeStep = 2,
            avgColNormalized = 0.5f,
        )

        val warmFrames = (0.040 * SoundSynthesizer.SAMPLE_RATE).toInt()
        synth.renderInterleavedPcm16(ShortArray(warmFrames * 2), warmFrames)

        synth.setMuted(true)
        val rampFrames = (0.040 * SoundSynthesizer.SAMPLE_RATE).toInt()
        synth.renderInterleavedPcm16(ShortArray(rampFrames * 2), rampFrames)

        val silentFrames = 512
        val silentBuf = ShortArray(silentFrames * 2)
        synth.renderInterleavedPcm16(silentBuf, silentFrames)
        assertTrue("Expected silence after mute ramp", silentBuf.all { it == 0.toShort() })

        val mutedSynth = SoundSynthesizer()
        mutedSynth.setMuted(true)
        mutedSynth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 0, matchSize = 3)),
            cascadeStep = 1,
            avgColNormalized = 0.5f,
        )
        assertEquals(0, mutedSynth.activeVoiceCount())
    }

    @Test
    fun grooveEngineRendersWarmBackingBedAndMusicMuteReachesSilence() {
        val synth = SoundSynthesizer()
        synth.setSfxEnabled(false)

        val twoSecFrames = SoundSynthesizer.SAMPLE_RATE * 2
        val pcm = ShortArray(twoSecFrames * 2)
        synth.renderInterleavedPcm16(pcm, twoSecFrames)

        val musicRms = rms(pcm, channel = 0, startFrame = SoundSynthesizer.SAMPLE_RATE / 2, frameCount = SoundSynthesizer.SAMPLE_RATE)
        assertTrue("Expected audible warm backing groove ($musicRms)", musicRms > 0.008)
        assertTrue("Backing groove should stay calm underneath Rhodes hero ($musicRms)", musicRms < 0.25)

        // Mute music -> after 30ms ramp + small tail margin, output must reach exact zero silence
        synth.setMusicEnabled(false)
        val rampFrames = (0.045 * SoundSynthesizer.SAMPLE_RATE).toInt()
        synth.renderInterleavedPcm16(ShortArray(rampFrames * 2), rampFrames)

        val quietBuf = ShortArray(1024 * 2)
        synth.renderInterleavedPcm16(quietBuf, 1024)
        assertTrue("Expected complete silence once both SFX and Music are off", quietBuf.all { it == 0.toShort() })
    }

    @Test
    fun lfoMatrixEnforcesWarmOpeningPocketFloorAndDensityTrim() {
        val groove = GrooveEngine(sampleRate = SoundSynthesizer.SAMPLE_RATE, seed = 42)
        val initialGains = groove.currentLfoGains()
        val warmCoreCount = listOf(
            initialGains[GrooveEngine.IDX_KICK],
            initialGains[GrooveEngine.IDX_BRUSH],
            initialGains[GrooveEngine.IDX_SHAKER],
            initialGains[GrooveEngine.IDX_BASS],
        ).count { it > 0.65f }
        assertTrue("Warm Opening must start with >= 2 core voices > 0.65 (got $warmCoreCount)", warmCoreCount >= 2)

        val dt = 256.0 / SoundSynthesizer.SAMPLE_RATE
        var minCoreMax = Float.MAX_VALUE
        var maxTrimmedSum = 0f

        // Advance 240 seconds across coprime periods
        val steps = (240.0 / dt).toInt()
        repeat(steps) {
            groove.updateLfoMatrix(dt)
            val g = groove.currentLfoGains()
            val coreMax = maxOf(
                g[GrooveEngine.IDX_KICK],
                g[GrooveEngine.IDX_BRUSH],
                g[GrooveEngine.IDX_SHAKER],
                g[GrooveEngine.IDX_BASS],
            )
            if (coreMax < minCoreMax) minCoreMax = coreMax
            val sum = g.sum()
            if (sum > maxTrimmedSum) maxTrimmedSum = sum
        }

        assertTrue("Pocket Floor should prevent dead-air valleys (minCoreMax=$minCoreMax)", minCoreMax >= 0.20f)
        assertTrue("Density Trim should cap total gain smoothly (maxTrimmedSum=$maxTrimmedSum)", maxTrimmedSum < 4.0f)
    }

    @Test
    fun softTileGravityPullsBassRootTowardMostClearedColor() {
        val trials = 600
        var baselineC2Count = 0
        val baselineGroove = GrooveEngine(sampleRate = SoundSynthesizer.SAMPLE_RATE, seed = 101)
        repeat(trials) {
            if (baselineGroove.chooseNextRoot() == 3) baselineC2Count++
        }

        var gravityC2Count = 0
        val gravityGroove = GrooveEngine(sampleRate = SoundSynthesizer.SAMPLE_RATE, seed = 101)
        repeat(trials) {
            // Color 4 (Ochre / C9sus) maps to C2 (root index 3)
            gravityGroove.recordClearedTiles(colorIndex = 4, count = 9)
            if (gravityGroove.chooseNextRoot() == 3) gravityC2Count++
        }

        assertTrue(
            "Soft Tile Gravity (4B) should meaningfully increase C2 selection ($gravityC2Count vs baseline $baselineC2Count)",
            gravityC2Count > baselineC2Count + 60,
        )
    }

    @Test
    fun octaveVarietyRotatesVoicingsAndRespectsTopThirdAndCascadeLift() {
        val synth = sfxOnlySynth()
        val group = listOf(ColorMatchGroup(colorIndex = 3, matchSize = 4))

        val v0 = synth.selectVoicedNotes(group, cascadeStep = 1, avgRow = 5f)
        val v1 = synth.selectVoicedNotes(group, cascadeStep = 1, avgRow = 5f)
        val v2 = synth.selectVoicedNotes(group, cascadeStep = 1, avgRow = 5f)

        assertNotEquals("Consecutive clears should rotate from Standard to Open Drop-2", v0, v1)
        assertNotEquals("Aqua (color 3) should rotate into Warm Low-Tuck on 3rd clear", v0, v2)
        assertTrue("All Standard/Drop-2/Low-Tuck notes stay within warm bounds", (v0 + v1 + v2).all { it in 140f..745f })

        val topThirdSynth = sfxOnlySynth()
        val lowRowNotes = topThirdSynth.selectVoicedNotes(
            listOf(ColorMatchGroup(colorIndex = 0, matchSize = 3)),
            cascadeStep = 1,
            avgRow = 6f,
        )
        val topThirdSynth2 = sfxOnlySynth()
        val highRowNotes = topThirdSynth2.selectVoicedNotes(
            listOf(ColorMatchGroup(colorIndex = 0, matchSize = 3)),
            cascadeStep = 1,
            avgRow = 1f,
        )
        assertTrue(
            "Top-third clear (avgRow < 3) should lift top note",
            highRowNotes.max() > lowRowNotes.max() && highRowNotes.max() <= 740f,
        )

        val cascade2Synth = sfxOnlySynth()
        val cascade2Notes = cascade2Synth.selectVoicedNotes(
            listOf(ColorMatchGroup(colorIndex = 0, matchSize = 4)),
            cascadeStep = 2,
            avgRow = 5f,
        )
        assertTrue("Cascade step 2 notes stay <= 740 Hz", cascade2Notes.all { it <= 740f })
        assertTrue("Cascade step 2 lifts upper notes", cascade2Notes.max() > 500f)
    }

    @Test
    fun colorRippleBuildsAscendingHarpArpeggioAndRendersWarmStereoSweep() {
        for (color in 0 until 5) {
            val arp = SoundSynthesizer.buildRippleArpeggio(color)
            assertTrue("Ripple arpeggio should span >= 7 warm tones", arp.size >= 7)
            assertEquals("Ripple arpeggio must be sorted ascending", arp.sorted(), arp)
            assertTrue("Ripple arpeggio stays in warm 146..880 Hz range", arp.all { it in 146f..880f })
        }

        val synth = sfxOnlySynth()
        val cols = listOf(0.1f, 0.25f, 0.4f, 0.55f, 0.7f, 0.85f, 0.95f)
        synth.triggerColorRipple(colorIndex = 2, tileColsNormalized = cols, waveDelayMs = 0, stepMs = 60)

        assertEquals("Expected 1 low root anchor + 7 ripple voices", 8, synth.activeVoiceCount())

        val frames = SoundSynthesizer.SAMPLE_RATE
        val pcm = ShortArray(frames * 2)
        synth.renderInterleavedPcm16(pcm, frames)
        val rmsL = rms(pcm, channel = 0, startFrame = 0, frameCount = frames)
        val rmsR = rms(pcm, channel = 1, startFrame = 0, frameCount = frames)
        assertTrue("Color ripple should render rich audible stereo audio (L=$rmsL, R=$rmsR)", rmsL > 0.015 && rmsR > 0.015)
    }

    @Test
    fun palmSpringsBrushPulseNeverTicksOnOdd16thNotes() {
        val style = PalmSpringsBrush()
        val rng = XorShift32(777)
        val hits = Array(6) { StepHit() }
        var offBeatBrushHits = 0

        repeat(16) {
            for (step in 0 until 32) {
                val count = style.fillStepHits(step, rng, hits)
                for (i in 0 until count) {
                    if (hits[i].voiceType == DrumVoiceType.SHAKER) {
                        assertTrue("Lazy brush pulse must only fire on even 8th steps (got step=$step)", (step and 1) == 0)
                        if ((step and 3) == 2) offBeatBrushHits++
                    }
                }
            }
        }
        assertTrue("Expected lazy off-beat brush pulses across 16 loops", offBeatBrushHits > 40)
    }
}
