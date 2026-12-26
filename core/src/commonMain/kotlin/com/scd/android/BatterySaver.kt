package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

import kotlin.concurrent.Volatile

object BatterySaver {
    var systemActive by mutableStateOf(false)
        internal set

    @Volatile
    var activeFast: Boolean = false
        private set

    private var started = false

    internal fun computeActive(manual: Boolean, auto: Boolean, system: Boolean): Boolean =
        manual || (auto && system)

    internal fun refreshFast(manual: Boolean = Prefs.batterySaver, auto: Boolean = Prefs.autoBatterySaver, system: Boolean = systemActive) {
        activeFast = computeActive(manual, auto, system)
    }

    val active: Boolean
        get() = computeActive(Prefs.batterySaver, Prefs.autoBatterySaver, systemActive)

    fun start(context: PlatformContext) {
        if (started) return
        started = true
        startPlatformBatterySaver(context) { enabled ->
            refreshFast(system = enabled)
            systemActive = enabled
        }
    }
}

internal expect fun startPlatformBatterySaver(context: PlatformContext, onUpdate: (Boolean) -> Unit)
