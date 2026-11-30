package com.scd.android

import kotlinx.coroutines.runBlocking
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LocalWaveformTest {
    @Test
    fun damagedFileDoesNotPreventReadingTheNextTrack() = runBlocking {
        val path = NSTemporaryDirectory().trimEnd('/') + "/" + NSUUID().UUIDString + ".wav"
        try {
            assertNull(readWaveformFile(path))
            Fs.writeAtomic(path, "invalid audio".encodeToByteArray())
            assertNull(readWaveformFile(path))

            val frames = 144 * 8
            val wav = ByteArray(44 + frames * 2)
            fun put(offset: Int, value: Int, bytes: Int) {
                repeat(bytes) { wav[offset + it] = (value ushr (it * 8)).toByte() }
            }
            "RIFF".encodeToByteArray().copyInto(wav)
            put(4, wav.size - 8, 4)
            "WAVEfmt ".encodeToByteArray().copyInto(wav, 8)
            put(16, 16, 4)
            put(20, 1, 2)
            put(22, 1, 2)
            put(24, 8000, 4)
            put(28, 16000, 4)
            put(32, 2, 2)
            put(34, 16, 2)
            "data".encodeToByteArray().copyInto(wav, 36)
            put(40, frames * 2, 4)
            repeat(frames) { put(44 + it * 2, 8192, 2) }
            Fs.writeAtomic(path, wav)
            val waveform = assertNotNull(readWaveformFile(path))
            assertEquals(144, waveform.size)
            assertEquals(1f, waveform.max())
        } finally {
            Fs.delete(path)
        }
    }
}
