package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

internal val LocalSettingsBackdrop = staticCompositionLocalOf<HazeState?> { null }

@Composable
internal fun Modifier.settingsGlass(shape: Shape, tinted: Boolean = false, frosted: Boolean = false): Modifier {
    val p = LocalGlass.current
    val fx = LocalFx.current
    val source = LocalSettingsBackdrop.current ?: LocalBackdropHaze.current
    val base = clip(shape)
    if (OledGuard.pureBlackActive(p.dark, Prefs.oledPureBlack)) {
        return base.background(Color.Black).glass(shape, p, shadow = 0.dp, tint = Color.Unspecified, borderColor = p.border, blur = false)
    }
    val surface = if (source != null && fx.blur) {
        base.hazeEffect(source) {
            blurEnabled = true
            blurRadius = ((if (frosted) 18f else 14f) * fx.blurScale).dp
            backgroundColor = p.bg
            tints = listOf(HazeTint(p.bg.copy(alpha = if (p.dark) .24f else .16f)))
            noiseFactor = .025f
        }
    } else base.background(p.bg.copy(alpha = if (p.dark) .22f else .12f))
    return surface.glass(shape, p, shadow = 0.dp, tint = if (tinted) p.glow else Color.Unspecified,
        borderColor = if (tinted) p.glowStrong else p.borderHi, blur = false)
}
