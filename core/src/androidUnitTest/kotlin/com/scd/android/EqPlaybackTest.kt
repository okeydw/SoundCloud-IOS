package com.scd.android

import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class EqPlaybackTest {
    private val original = EqLive.params

    @After fun restore() = EqLive.publish(original.enabled, original.gains.toList(), original.preamp)

    @Test fun bypassTracksLiveChangesAndSeekClearsFilterHistory() {
        EqLive.publish(false, emptyList(), 0.0)
        val dsp = EqDsp()
        dsp.configure(48000, 2)
        assertTrue(dsp.bypassBuffer())
        EqLive.publish(true, List(EqCurve.BANDS) { 4.0 }, -4.0)
        assertFalse(dsp.bypassBuffer())
        repeat(3000) {
            dsp.beginFrame()
            assertTrue(dsp.process(0, 0.5).isFinite())
        }
        assertFalse(dsp.bypass)
        dsp.reset()
        assertEquals(0.0, dsp.process(0, 0.0), 0.0)
        EqLive.publish(false, emptyList(), 0.0)
        repeat(3000) { dsp.beginFrame() }
        assertTrue(dsp.bypassBuffer())
    }

    @Test fun varispeedOnlyWhenAutoAndRateChanged() {
        assertFalse(SpeedPitch.useVarispeed(1.0f, SpeedPitch.MODE_AUTO))
        assertFalse(SpeedPitch.useVarispeed(1.0f, SpeedPitch.MODE_MANUAL))
        assertFalse(SpeedPitch.useVarispeed(1.0004f, SpeedPitch.MODE_AUTO))
        assertTrue(SpeedPitch.useVarispeed(1.25f, SpeedPitch.MODE_AUTO))
        assertTrue(SpeedPitch.useVarispeed(0.85f, SpeedPitch.MODE_AUTO))
        assertFalse(SpeedPitch.useVarispeed(1.25f, SpeedPitch.MODE_MANUAL))
    }

    @Test fun watchdogNormalAdvancingFramesReturnsNone() {
        val watchdog = TapWatchdog()
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 0L, 0L, 0L))
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 1_500L, 66_000L, 1_500_000_000L))
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 34_000L, 1_500_000L, 34_000_000_000L))
        assertFalse(watchdog.hasRetried)
    }

    @Test fun watchdogStallAtStartReplaysThenDropsTap() {
        val watchdog = TapWatchdog()
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 0L, 0L, 0L))
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 1_000L, 0L, 1_000_000_000L))
        assertEquals(TapWatchdogAction.REPLAY, watchdog.check(true, 1_300L, 0L, 1_300_000_000L))
        assertTrue(watchdog.hasRetried)
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 1_300L, 0L, 2_000_000_000L))
        assertEquals(TapWatchdogAction.DROP_TAP, watchdog.check(true, 2_600L, 0L, 3_300_000_000L))
    }

    @Test fun watchdogMidTrackStallAndResumeResetsState() {
        val watchdog = TapWatchdog()
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 34_000L, 50_000L, 1_000_000_000L))
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 34_500L, 50_000L, 1_500_000_000L))
        assertEquals(TapWatchdogAction.REPLAY, watchdog.check(true, 35_300L, 50_000L, 2_300_000_000L))
        assertTrue(watchdog.hasRetried)
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 35_500L, 52_048L, 2_600_000_000L))
        assertFalse(watchdog.hasRetried)
    }

    @Test fun watchdogWallClockStallTriggersReplay() {
        val watchdog = TapWatchdog()
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 34_000L, 10_000L, 1_000_000_000L))
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 34_000L, 10_000L, 2_500_000_000L))
        assertEquals(TapWatchdogAction.REPLAY, watchdog.check(true, 34_000L, 10_000L, 2_900_000_000L))
    }

    @Test fun watchdogPauseResetsStallTimer() {
        val watchdog = TapWatchdog()
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 34_000L, 10_000L, 1_000_000_000L))
        assertEquals(TapWatchdogAction.NONE, watchdog.check(false, 34_000L, 10_000L, 5_000_000_000L))
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 34_000L, 10_000L, 6_000_000_000L))
        assertEquals(TapWatchdogAction.NONE, watchdog.check(true, 34_500L, 10_000L, 7_000_000_000L))
        assertFalse(watchdog.hasRetried)
    }
}
