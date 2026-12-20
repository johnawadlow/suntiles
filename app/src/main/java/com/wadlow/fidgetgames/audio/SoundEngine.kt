package com.wadlow.fidgetgames.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import com.wadlow.fidgetgames.game.ColorMatchGroup
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class SoundEngine {
    private sealed interface Command {
        data class Clear(
            val colorGroups: List<ColorMatchGroup>,
            val cascadeStep: Int,
            val avgColNormalized: Float,
            val avgRow: Float,
            val strumMs: Int,
        ) : Command

        data class ColorRipple(
            val colorIndex: Int,
            val tileColsNormalized: List<Float>,
            val waveDelayMs: Int,
            val stepMs: Int,
        ) : Command

        data class SetMusicEnabled(val enabled: Boolean) : Command
        data class SetSfxEnabled(val enabled: Boolean) : Command
    }

    private val commands = ConcurrentLinkedQueue<Command>()
    private val synthesizer = SoundSynthesizer(SoundSynthesizer.SAMPLE_RATE)

    private val stateLock = ReentrantLock()
    private val resumeCondition = stateLock.newCondition()

    @Volatile
    private var released = false

    @Volatile
    private var paused = true

    private var audioTrack: AudioTrack? = null
    private var renderThread: Thread? = null

    fun playMatchClear(
        colorGroups: List<ColorMatchGroup>,
        cascadeStep: Int,
        avgColNormalized: Float,
        avgRow: Float = 4f,
        strumMs: Int = 34,
    ) {
        if (released) return
        commands.add(Command.Clear(colorGroups, cascadeStep, avgColNormalized, avgRow, strumMs))
    }

    fun playColorRipple(
        colorIndex: Int,
        tileColsNormalized: List<Float>,
        waveDelayMs: Int = 0,
        stepMs: Int = 62,
    ) {
        if (released) return
        commands.add(Command.ColorRipple(colorIndex, tileColsNormalized, waveDelayMs, stepMs))
    }

    fun setMusicEnabled(enabled: Boolean) {
        if (released) return
        commands.add(Command.SetMusicEnabled(enabled))
    }

    fun setSfxEnabled(enabled: Boolean) {
        if (released) return
        commands.add(Command.SetSfxEnabled(enabled))
    }

    fun resume() {
        stateLock.withLock {
            if (released) return
            if (renderThread == null) {
                startThreadLocked()
            }
            paused = false
            resumeCondition.signalAll()
        }
    }

    fun pause() {
        stateLock.withLock {
            paused = true
            val track = audioTrack
            if (track != null && track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                runCatching {
                    track.pause()
                    track.flush()
                }
            }
        }
    }

    fun release() {
        val threadToJoin: Thread?
        stateLock.withLock {
            if (released) return
            released = true
            paused = false
            val track = audioTrack
            if (track != null && track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                runCatching {
                    track.pause()
                    track.flush()
                }
            }
            resumeCondition.signalAll()
            threadToJoin = renderThread
            renderThread = null
        }
        runCatching { threadToJoin?.join(400L) }
    }

    private fun startThreadLocked() {
        val thread = Thread(::runAudioLoop, "SuntileAudio")
        thread.isDaemon = true
        renderThread = thread
        thread.start()
    }

    private fun runAudioLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)

        val track = createAudioTrack() ?: return
        stateLock.withLock {
            if (released) {
                track.release()
                return
            }
            audioTrack = track
        }

        val pcmBuffer = ShortArray(RENDER_BLOCK_FRAMES * CHANNEL_COUNT)
        try {
            while (!released) {
                stateLock.withLock {
                    while (paused && !released) {
                        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            runCatching {
                                track.pause()
                                track.flush()
                            }
                        }
                        resumeCondition.await()
                    }
                }
                if (released) break

                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    runCatching { track.play() }
                }

                drainCommands()
                synthesizer.renderInterleavedPcm16(pcmBuffer, RENDER_BLOCK_FRAMES)

                val written = track.write(pcmBuffer, 0, pcmBuffer.size, AudioTrack.WRITE_BLOCKING)
                if (written < 0) {
                    break
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            stateLock.withLock {
                audioTrack = null
            }
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                }
                track.release()
            }
        }
    }

    private fun drainCommands() {
        while (true) {
            val cmd = commands.poll() ?: break
            when (cmd) {
                is Command.SetMusicEnabled -> synthesizer.setMusicEnabled(cmd.enabled)
                is Command.SetSfxEnabled -> synthesizer.setSfxEnabled(cmd.enabled)
                is Command.Clear -> synthesizer.triggerMatchClear(
                    colorGroups = cmd.colorGroups,
                    cascadeStep = cmd.cascadeStep,
                    avgColNormalized = cmd.avgColNormalized,
                    avgRow = cmd.avgRow,
                    strumMs = cmd.strumMs,
                )
                is Command.ColorRipple -> synthesizer.triggerColorRipple(
                    colorIndex = cmd.colorIndex,
                    tileColsNormalized = cmd.tileColsNormalized,
                    waveDelayMs = cmd.waveDelayMs,
                    stepMs = cmd.stepMs,
                )
            }
        }
    }

    private fun createAudioTrack(): AudioTrack? {
        val sampleRate = SoundSynthesizer.SAMPLE_RATE
        val minBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBytes <= 0) return null

        val targetBytes = TARGET_BUFFER_FRAMES * BYTES_PER_FRAME
        val bufferBytes = maxOf(minBytes, targetBytes)

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()

        val track = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } else {
            AudioTrack(
                attributes,
                format,
                bufferBytes,
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE,
            )
        }

        return if (track.state == AudioTrack.STATE_INITIALIZED) {
            track
        } else {
            track.release()
            null
        }
    }

    companion object {
        private const val CHANNEL_COUNT = 2
        private const val BYTES_PER_FRAME = CHANNEL_COUNT * 2
        private const val TARGET_BUFFER_FRAMES = 1024
        private const val RENDER_BLOCK_FRAMES = 256
    }
}
