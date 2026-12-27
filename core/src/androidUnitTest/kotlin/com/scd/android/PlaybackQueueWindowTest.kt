package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackQueueWindowTest {
    @Test fun returnsNullForSmallListsOrInvalidIndex() {
        assertNull(Playback.queueWindow(size = 20, start = 5))
        assertNull(Playback.queueWindow(size = 48, start = 0))
        assertNull(Playback.queueWindow(size = 100, start = -1))
        assertNull(Playback.queueWindow(size = 100, start = 100))
    }

    @Test fun slicesWindowAroundStartIndex() {
        assertEquals(0..25, Playback.queueWindow(size = 200, start = 0))
        assertEquals(35..75, Playback.queueWindow(size = 200, start = 50))
        assertEquals(184..199, Playback.queueWindow(size = 200, start = 199))
    }
}
