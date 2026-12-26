package com.scd.android

actual object StreamInfo {
    actual fun badge(urn: String?) = if (wasHq(urn)) "HQ" else "SQ"
    actual fun wasHq(urn: String?): Boolean = ScDataSource.wasHq(urn)
}
