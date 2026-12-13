package com.wadlow.fidgetgames

import com.wadlow.fidgetgames.audio.SoundSynthesizer
import com.wadlow.fidgetgames.game.ColorMatchGroup
import org.junit.Assert.assertEquals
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

        // Verify C9sus (color 4) inserts G4 (392 Hz) in ascending order on 5+ clears
        assertEquals(
            listOf(261.63f, 349.23f, 392.00f, 466.16f, 587.33f),
            SoundSynthesizer.chordNotesFor(4, matchSize = 5),
        )
    }

    @Test
    fun matchSizeAllocatesExpectedVoiceCountAndPansStereo() {
        val leftSynth = SoundSynthesizer()
        leftSynth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 2, matchSize = 3)),
            cascadeStep = 1,
            avgColNormalized = 0f,
        )
        assertEquals(3, leftSynth.activeVoiceCount())

        val fiveMatchSynth = SoundSynthesizer()
        fiveMatchSynth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 0, matchSize = 5)),
            cascadeStep = 1,
            avgColNormalized = 0.5f,
        )
        assertEquals(5, fiveMatchSynth.activeVoiceCount())

        // Cascade step 3+ adds 1 whisper upper-octave shimmer voice
        val cascadeSynth = SoundSynthesizer()
        cascadeSynth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 1, matchSize = 4)),
            cascadeStep = 3,
            avgColNormalized = 0.5f,
        )
        assertEquals(5, cascadeSynth.activeVoiceCount())

        val frames = SoundSynthesizer.SAMPLE_RATE / 5 // 200ms
        val leftBuf = ShortArray(frames * 2)
        leftSynth.renderInterleavedPcm16(leftBuf, frames)
        val leftL = rms(leftBuf, channel = 0, startFrame = 0, frameCount = frames)
        val leftR = rms(leftBuf, channel = 1, startFrame = 0, frameCount = frames)
        assertTrue("Expected audible left signal, got $leftL", leftL > 0.02)
        assertTrue("Expected left-panned clear louder on L ($leftL) than R ($leftR)", leftL > leftR)

        val rightSynth = SoundSynthesizer()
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
        val synth = SoundSynthesizer()
        synth.triggerMatchClear(
            colorGroups = listOf(ColorMatchGroup(colorIndex = 2, matchSize = 4)),
            cascadeStep = 1,
            avgColNormalized = 0.5f,
        )

        val totalFrames = SoundSynthesizer.SAMPLE_RATE * 4 // 4 seconds
        val pcm = ShortArray(totalFrames * 2)
        synth.renderInterleavedPcm16(pcm, totalFrames)

        val windowFrames = SoundSynthesizer.SAMPLE_RATE / 10 // 100ms
        val initialRms = rms(pcm, channel = 0, startFrame = 441, frameCount = windowFrames)
        val echoRms = rms(pcm, channel = 0, startFrame = (0.48 * SoundSynthesizer.SAMPLE_RATE).toInt(), frameCount = windowFrames)
        val lateTailRms = rms(pcm, channel = 0, startFrame = (3.5 * SoundSynthesizer.SAMPLE_RATE).toInt(), frameCount = windowFrames)

        assertTrue("Initial chord should be audible ($initialRms)", initialRms > 0.02)
        assertTrue("440ms tape delay region should carry audible warmth ($echoRms)", echoRms > 0.005)
        assertTrue("Tape delay must decay stably over time ($lateTailRms < $echoRms)", lateTailRms < echoRms * 0.25)
    }

    @Test
    fun heavyMultiChordCascadeRespects24VoicePolyphonyAndSoftLimitsCleanly() {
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
        val rampFrames = (0.030 * SoundSynthesizer.SAMPLE_RATE).toInt()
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
}
