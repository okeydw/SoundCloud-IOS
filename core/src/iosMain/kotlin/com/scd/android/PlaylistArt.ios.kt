@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.scd.android

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.*
import platform.UIKit.*

actual suspend fun platformArtHash(track: Track): Long? {
    val image = Downloads.artPath(track.urn)?.let { UIImage.imageWithContentsOfFile(it) } ?: return null
    val cgImage = image.CGImage ?: return null
    val pixels = ByteArray(64)
    val color = CGColorSpaceCreateDeviceGray() ?: return null
    try {
        pixels.usePinned { pinned ->
            val ctx = CGBitmapContextCreate(pinned.addressOf(0), 8u, 8u, 8u, 8u, color, 0u) ?: return null
            try {
                CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, 8.0, 8.0), cgImage)
            } finally { CGContextRelease(ctx) }
        }
    } finally { CGColorSpaceRelease(color) }
    return averageCoverHash(pixels)
}
