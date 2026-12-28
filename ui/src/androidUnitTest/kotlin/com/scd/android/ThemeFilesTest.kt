package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeFilesTest {
    @Test fun v2RoundTripPreservesEffectsAndThemeFields() {
        val original = ThemeFile(
            version = ThemeFiles.CURRENT_VERSION,
            name = "Test",
            accent = 0xFFFF5500.toInt(),
            themeMode = "dark",
            desktopThemePreset = "midnight",
            trackHighlightColor = "none",
            effects = ThemeEffectsPack(
                mode = "balance",
                custom = true,
                blur = true,
                blurStrength = 1.25f,
                orbs = 1,
                ambientLoops = false,
            ),
        )
        val encoded = ThemeFiles.encodeFile(original)
        val decoded = ThemeFiles.decodeFile(encoded)
        assertNotNull(decoded)
        assertEquals(2, decoded!!.version)
        assertEquals("dark", decoded.themeMode)
        assertEquals("midnight", decoded.desktopThemePreset)
        assertEquals("none", decoded.trackHighlightColor)
        assertEquals(true, decoded.effects!!.custom)
        assertEquals(1.25f, decoded.effects!!.blurStrength, 0.001f)
        assertFalse(decoded.effects!!.ambientLoops)
    }

    @Test fun v1JsonRemainsBackwardCompatible() {
        val legacy = """{"version":1,"name":"Old","accent":-43776,"headerAlpha":0.8}"""
        val decoded = ThemeFiles.decodeFile(legacy)
        assertNotNull(decoded)
        assertEquals(1, decoded!!.version)
        assertNull(decoded.effects)
        assertNull(decoded.themeMode)
    }
}
