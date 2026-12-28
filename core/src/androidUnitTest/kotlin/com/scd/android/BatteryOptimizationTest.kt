package com.scd.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryOptimizationTest {
    @Test fun batterySaverCombinesManualAndAutoWithSystem() {
        assertFalse(BatterySaver.computeActive(manual = false, auto = false, system = false))
        assertFalse(BatterySaver.computeActive(manual = false, auto = false, system = true))
        assertTrue(BatterySaver.computeActive(manual = false, auto = true, system = true))
        assertFalse(BatterySaver.computeActive(manual = false, auto = true, system = false))
        assertTrue(BatterySaver.computeActive(manual = true, auto = false, system = false))
    }
}
