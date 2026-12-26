package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CoverHashTest {
    @Test fun luminancePatternSurvivesBrightnessChanges() {
        fun tile(left: Int, right: Int) = ByteArray(64) { (if (it % 8 < 4) left else right).toByte() }
        val original = averageCoverHash(tile(40, 160))
        assertEquals(original, averageCoverHash(tile(90, 210)))
        assertNotEquals(original, averageCoverHash(tile(160, 40)))
    }
}
