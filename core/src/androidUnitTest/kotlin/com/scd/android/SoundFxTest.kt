package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SoundFxTest {
    @Test fun bypassesWhenDisabledOrZeroed() {
        SoundFxLive.publish(SoundFxParams(enabled = false, reverb = 0.5f, eightD = true, bassDb = 6f))
        val dsp = SoundFxDsp()
        dsp.configure(44_100, 2)
        assertTrue(dsp.bypass)
        assertTrue(dsp.bypassBuffer())

        SoundFxLive.publish(SoundFxParams(enabled = true, reverb = 0f, eightD = false, bassDb = 0f))
        assertTrue(dsp.bypass)
        assertTrue(dsp.bypassBuffer())
    }

    @Test fun processesStereoEightDAndReverbAndBassStably() {
        SoundFxLive.publish(SoundFxParams(enabled = true, reverb = 0.45f, room = 0.7f, warmth = 0.6f, eightD = true, eightDHz = 0.2f, bassDb = 8f))
        val dsp = SoundFxDsp()
        dsp.configure(48_000, 2)
        assertFalse(dsp.bypass)
        var maxDiff = 0.0
        repeat(2048) { i ->
            dsp.beginFrame()
            val x = if (i % 100 < 50) 0.4 else -0.4
            val (l, r) = dsp.processStereo(x, x)
            assertTrue(l.isFinite() && r.isFinite())
            val d = abs(l - r)
            if (d > maxDiff) maxDiff = d
        }
        assertTrue(maxDiff > 0.02)
        SoundFxLive.publish(SoundFxParams())
    }

    @Test fun softLimitPreservesQuietAndShapesLoud() {
        assertEquals(0.5, softLimit(0.5), 1e-9)
        assertEquals(-0.9, softLimit(-0.9), 1e-9)
        val loud = softLimit(3.0)
        assertTrue(loud in 0.92..1.0)
        assertEquals(0.0, softLimit(Double.NaN), 0.0)
    }

    @Test fun presetCatalogHasRequiredModes() {
        val ids = SoundFxPresets.all.map { it.id }.toSet()
        assertTrue(SoundFxPresets.OFF in ids)
        assertTrue(SoundFxPresets.SLOWED in ids)
        assertTrue(SoundFxPresets.SPED_UP in ids)
        assertTrue(SoundFxPresets.EIGHT_D in ids)
        assertTrue(SoundFxPresets.BASS in ids)
        assertEquals(3, SoundFxPresets.spaces.size)
    }
}
