package com.scd.android

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetooth
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive

@OptIn(ExperimentalForeignApi::class)
actual class MicCapture actual constructor() {
    private var engine: AVAudioEngine? = null
    private var tapped = false

    actual fun start(
        onI16: (ShortArray, Int, Int, Int) -> Unit,
        onF32: (FloatArray, Int, Int, Int) -> Unit,
    ): Boolean {
        stop()
        val session = AVAudioSession.sharedInstance()
        val opts = AVAudioSessionCategoryOptionDefaultToSpeaker or AVAudioSessionCategoryOptionAllowBluetooth
        val configured = runCatching {
            session.setCategory(AVAudioSessionCategoryPlayAndRecord, withOptions = opts, error = null) &&
                session.setActive(true, error = null)
        }.getOrDefault(false)
        if (!configured) return false

        val audioEngine = AVAudioEngine()
        val input = audioEngine.inputNode
        val format = input.outputFormatForBus(0u)
        val sr = format.sampleRate.toInt()
        val channels = format.channelCount.toInt().coerceAtLeast(1)
        if (sr <= 0 || channels <= 0) {
            restorePlaybackSession()
            return false
        }

        val interleaved = format.isInterleaved()
        input.installTapOnBus(0u, bufferSize = 4096u, format = format) { buffer, _ ->
            val buf = buffer ?: return@installTapOnBus
            val frames = buf.frameLength.toInt()
            if (frames <= 0) return@installTapOnBus
            val ptr = buf.floatChannelData ?: return@installTapOnBus
            if (interleaved) {
                val ch0 = ptr[0] ?: return@installTapOnBus
                val total = frames * channels
                val arr = FloatArray(total) { i -> ch0[i] }
                onF32(arr, total, sr, channels)
            } else {
                val inv = 1f / channels.toFloat()
                val mono = FloatArray(frames)
                for (c in 0 until channels) {
                    val chPtr = ptr[c] ?: continue
                    for (i in 0 until frames) {
                        mono[i] += chPtr[i] * inv
                    }
                }
                onF32(mono, frames, sr, 1)
            }
        }
        tapped = true

        val started = runCatching { audioEngine.startAndReturnError(null) }.getOrDefault(false)
        if (!started) {
            runCatching { input.removeTapOnBus(0u) }
            tapped = false
            runCatching { audioEngine.stop() }
            restorePlaybackSession()
            return false
        }
        engine = audioEngine
        return true
    }

    actual fun stop() {
        val active = engine
        engine = null
        if (active != null) {
            if (tapped) {
                runCatching { active.inputNode.removeTapOnBus(0u) }
                tapped = false
            }
            runCatching { active.stop() }
        }
        restorePlaybackSession()
    }

    private fun restorePlaybackSession() {
        runCatching {
            AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, error = null)
        }
    }
}
