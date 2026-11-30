package com.scd.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class RecordedTrackDirectoryTest {
    @Test
    fun acceptsTheSavedDirectoryEvenWhenTheCardIsDetached() {
        val path = "/storage/ABCD-1234/Android/data/com.scd.android.full/files/tracks"
        assertEquals(File(path), recordedTrackDirectory(path, "com.scd.android.full"))
        assertNull(recordedTrackDirectory(path, "com.scd.android"))
        assertNull(recordedTrackDirectory(path + "/..", "com.scd.android.full"))
    }
}
