package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricCharHighlightTest {
    @Test fun interpolatesProgressLinearlyWithoutWordTags() {
        val line = LyricLine(timeMs = 1_000L, text = "hello world")
        assertEquals(0f, line.highlightProgress(500L, 3_000L), 0.001f)
        val mid = line.highlightProgress(1_770L, 3_000L)
        assertTrue(mid in 0.4f..0.6f)
        assertEquals(1f, line.highlightProgress(4_000L, 3_000L), 0.001f)
    }

    @Test fun interpolatesProgressWithWordTags() {
        val words = listOf(LyricWord(0, 1_000L), LyricWord(6, 2_000L))
        val line = LyricLine(timeMs = 1_000L, text = "hello world", words = words)
        assertEquals(0f, line.highlightProgress(900L, 3_000L), 0.001f)
        val p = line.highlightProgress(1_500L, 3_000L)
        assertTrue(p in 0.2f..0.35f)
        assertEquals(1f, line.highlightProgress(3_500L, 3_000L), 0.001f)
    }
}
