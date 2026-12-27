package com.scd.android

actual suspend fun platformArtHash(track: Track): Long? {
    val local = Downloads.artPathOrNull(track.urn) ?: return null
    val bmp = android.graphics.BitmapFactory.decodeFile(
        local, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }
    ) ?: return null
    val tiny = android.graphics.Bitmap.createScaledBitmap(bmp, 8, 8, true)
    val gray = IntArray(64) { i ->
        val p = tiny.getPixel(i % 8, i / 8)
        ((p shr 16 and 0xFF) * 30 + (p shr 8 and 0xFF) * 59 + (p and 0xFF) * 11) / 100
    }
    if (tiny !== bmp) tiny.recycle()
    bmp.recycle()
    val avg = gray.average()
    var h = 0L
    gray.forEachIndexed { i, g -> if (g >= avg) h = h or (1L shl i) }
    return h
}
