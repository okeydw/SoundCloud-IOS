package com.scd.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FxConfigTest {
    @Test fun blurEnabledOnlyInMaxPreset() {
        assertTrue(fxForPreset(FxMode.Max, blurSupported = true).blur)
        assertFalse(fxForPreset(FxMode.Max, blurSupported = false).blur)
        assertFalse(fxForPreset(FxMode.Balance, blurSupported = true).blur)
        assertFalse(fxForPreset(FxMode.Light, blurSupported = true).blur)
        assertFalse(fxForPreset(FxMode.Off, blurSupported = true).blur)
    }

    @Test fun ambientLoopsDisabledInLightAndOff() {
        assertTrue(fxForPreset(FxMode.Max, blurSupported = true).ambientLoops)
        assertTrue(fxForPreset(FxMode.Balance, blurSupported = true).ambientLoops)
        assertFalse(fxForPreset(FxMode.Light, blurSupported = true).ambientLoops)
        assertFalse(fxForPreset(FxMode.Off, blurSupported = true).ambientLoops)
    }
}
