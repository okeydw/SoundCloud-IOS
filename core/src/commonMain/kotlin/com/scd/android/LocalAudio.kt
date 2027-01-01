package com.scd.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object LocalAudio {
    const val PREFIX = "local:tracks:"

    var metadataVersion by mutableStateOf(0)
    var importFile: (suspend (path: String, fileName: String) -> Track?)? = null
    var updateTrack: (suspend (urn: String, title: String, artist: String, artBytes: ByteArray?) -> Track?)? = null
    var pickAudio: (((path: String, fileName: String) -> Unit) -> Unit)? = null
    var pickImage: (((bytes: ByteArray) -> Unit) -> Unit)? = null

    fun isLocal(urn: String?): Boolean = urn?.startsWith(PREFIX) == true

    fun urnFor(seed: String): String {
        var h1 = 0xcbf29ce484222325uL
        var h2 = 0x517cc1b727220a95uL
        for (ch in seed) {
            val c = ch.code.toULong()
            h1 = (h1 xor c) * 0x100000001b3uL
            h2 = (h2 xor (c + 0x9e3779b97f4a7c15uL)) * 0x100000001b3uL
        }
        return PREFIX + h1.toString(16).padStart(16, '0') + h2.toString(16).padStart(16, '0')
    }
}
