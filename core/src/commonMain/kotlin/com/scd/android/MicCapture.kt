package com.scd.android

expect class MicCapture() {
    fun start(
        onI16: (ShortArray, Int, Int, Int) -> Unit,
        onF32: (FloatArray, Int, Int, Int) -> Unit,
    ): Boolean

    fun stop()
}
