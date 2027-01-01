package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object TrackClipControl {
    private val activeOverrides = mutableStateMapOf<String, Boolean>()
    private val downloading = mutableStateMapOf<String, Boolean>()
    var stickyEnabled by mutableStateOf<Boolean?>(null)
        private set

    fun isEnabled(urn: String?): Boolean =
        if (urn == null) (stickyEnabled ?: Prefs.videoArtwork) else (activeOverrides[urn] ?: stickyEnabled ?: Prefs.videoArtwork)

    fun isDownloading(urn: String?): Boolean = urn != null && downloading[urn] == true

    fun setDownloading(urn: String, value: Boolean) {
        if (value) downloading[urn] = true else downloading.remove(urn)
    }

    fun setEnabled(urn: String, enabled: Boolean) {
        activeOverrides[urn] = enabled
    }

    fun setSticky(urn: String, enabled: Boolean) {
        stickyEnabled = enabled
        activeOverrides[urn] = enabled
    }

    fun toggle(urn: String) {
        activeOverrides[urn] = !isEnabled(urn)
    }

    fun onGlobalVideoArtworkChanged() {
        stickyEnabled = null
        activeOverrides.clear()
    }

    fun clearOverrides() {
        stickyEnabled = null
        activeOverrides.clear()
    }
}
