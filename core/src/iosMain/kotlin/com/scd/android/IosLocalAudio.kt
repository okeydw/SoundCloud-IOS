package com.scd.android

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.AVFoundation.AVMetadataCommonKeyArtist
import platform.AVFoundation.AVMetadataCommonKeyArtwork
import platform.AVFoundation.AVMetadataCommonKeyTitle
import platform.AVFoundation.AVMetadataItem
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.commonMetadata
import platform.AVFoundation.dataValue
import platform.AVFoundation.duration
import platform.AVFoundation.stringValue
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy

internal data class LocalAudioMeta(
    val title: String,
    val artist: String,
    val durationMs: Long,
    val artwork: ByteArray?,
)

@OptIn(ExperimentalForeignApi::class)
internal fun readLocalAudioMeta(path: String): LocalAudioMeta {
    var title = ""
    var artist = ""
    var durationMs = 0L
    var artwork: ByteArray? = null
    runCatching {
        val asset = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), options = null)
        val secs = CMTimeGetSeconds(asset.duration)
        if (secs.isFinite() && secs > 0.0) durationMs = (secs * 1000.0).toLong()
        val items = asset.commonMetadata
        for (raw in items) {
            val item = raw as? AVMetadataItem ?: continue
            when (item.commonKey) {
                AVMetadataCommonKeyTitle -> if (title.isBlank()) title = item.stringValue?.trim().orEmpty()
                AVMetadataCommonKeyArtist -> if (artist.isBlank()) artist = item.stringValue?.trim().orEmpty()
                AVMetadataCommonKeyArtwork -> if (artwork == null) {
                    artwork = item.dataValue?.let(::nsDataToBytes)
                }
            }
        }
    }
    return LocalAudioMeta(title, artist, durationMs, artwork)
}

@OptIn(ExperimentalForeignApi::class)
internal fun compressLocalCover(bytes: ByteArray): ByteArray? = runCatching {
    if (bytes.isEmpty()) return@runCatching null
    val image = UIImage.imageWithData(bytes.toNSData()) ?: return@runCatching null
    val (width, height) = image.size.useContents { width to height }
    if (!width.isFinite() || !height.isFinite() || width <= 0.0 || height <= 0.0) return@runCatching null
    val scale = minOf(1.0, 1024.0 / maxOf(width, height))
    val targetW = (width * scale).coerceAtLeast(1.0)
    val targetH = (height * scale).coerceAtLeast(1.0)
    UIGraphicsBeginImageContextWithOptions(CGSizeMake(targetW, targetH), false, 1.0)
    val jpeg = try {
        image.drawInRect(CGRectMake(0.0, 0.0, targetW, targetH))
        UIGraphicsGetImageFromCurrentImageContext()?.let { UIImageJPEGRepresentation(it, 0.86) }
    } finally {
        UIGraphicsEndImageContext()
    }
    jpeg?.let(::nsDataToBytes)
}.getOrNull()

@OptIn(ExperimentalForeignApi::class)
private fun nsDataToBytes(data: NSData): ByteArray {
    val size = data.length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
    return out
}
