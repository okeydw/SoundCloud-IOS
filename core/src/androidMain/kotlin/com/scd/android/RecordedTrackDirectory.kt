package com.scd.android

import java.io.File

internal fun recordedTrackDirectory(path: String, packageName: String): File? {
    val volume = path.removePrefix("/storage/").substringBefore('/')
    if (volume.isEmpty() || volume == "." || volume == "..") return null
    val expected = "/storage/$volume/Android/data/$packageName/files/tracks"
    return if (path == expected) File(path) else null
}
