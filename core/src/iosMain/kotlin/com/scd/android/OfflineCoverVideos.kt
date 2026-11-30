package com.scd.android

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.tracksWithMediaType
import platform.AVFoundation.AVURLAsset
import platform.Foundation.*

@OptIn(ExperimentalForeignApi::class)
object OfflineCoverVideos {
    private val urnPattern = Regex("soundcloud:tracks:([0-9]+)")

    private fun folder(urn: String, pinned: Boolean = true): String? = urnPattern.matchEntire(urn)?.groupValues?.get(1)?.let {
        if (pinned) Dirs.sub("downloads") + "/sc-$it.videos" else StreamFiles.visualDirectory(urn)
    }

    suspend fun saved(urn: String): List<TrackVideo> = withContext(IoDispatcher) {
        listOfNotNull(folder(urn).takeIf { Downloads.isDownloaded(urn) }, folder(urn, false)).flatMap(Fs::list).mapNotNull { path ->
            val uri = NSURL.fileURLWithPath(path).absoluteString ?: return@mapNotNull null
            VideoCovers.local(path.substringAfterLast('/'), uri)?.takeIf { StreamFiles.sizeOf(path) > 0L }
        }
    }

    fun remove(urn: String) { folder(urn)?.let { Fs.delete(it) } }

    suspend fun save(track: Track, candidates: List<TrackVideo>): Boolean = withContext(IoDispatcher) {
        val pinned = Downloads.isDownloaded(track.urn)
        val dir = folder(track.urn, pinned) ?: return@withContext false
        if (Prefs.offline || candidates.none { it.kind in VideoCovers.kinds }) return@withContext false
        val revision = Downloads.videoRevision(track.urn)
        val manager = NSFileManager.defaultManager
        val tmp = Dirs.sub("downloads") + "/" + NSUUID.UUID().UUIDString + ".part.mp4"
        try {
            for (video in candidates.filter { it.kind in VideoCovers.kinds }) {
                val target = dir + "/" + VideoCovers.name(video)
                if (StreamFiles.sizeOf(target) > 0L) return@withContext true
                val cached = folder(track.urn, false) + "/" + VideoCovers.name(video)
                if (pinned && Fs.exists(cached)) {
                    val copied = Downloads.finishVideoDownload(track.urn, revision, true) {
                        Fs.mkdirs(dir)
                        manager.copyItemAtPath(cached, target, null)
                    }
                    if (copied) return@withContext true
                }
                for (source in video.sources()) {
                    currentCoroutineContext().ensureActive()
                    if (Prefs.offline) return@withContext false
                    Fs.delete(tmp)
                    if (!fetch(source, tmp)) continue
                    val asset = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(tmp), null)
                    if (asset.tracksWithMediaType(AVMediaTypeVideo).isEmpty()) continue
                    return@withContext Downloads.finishVideoDownload(track.urn, revision, pinned) {
                        Fs.mkdirs(dir)
                        StreamFiles.sizeOf(target) > 0L || manager.moveItemAtPath(tmp, target, null)
                    }
                }
            }
            false
        } finally { Fs.delete(tmp) }
    }

    private suspend fun fetch(source: String, target: String): Boolean {
        val url = NSURL.URLWithString(source) ?: return false
        return suspendCancellableCoroutine { continuation ->
            val task = NSURLSession.sharedSession.downloadTaskWithURL(url) { file, response, error ->
                val http = response as? NSHTTPURLResponse
                val path = file?.path
                val expected = http?.expectedContentLength ?: -1L
                val size = path?.let(StreamFiles::sizeOf) ?: 0L
                val received = continuation.isActive && error == null && http?.statusCode == 200L &&
                    path != null && size > 0L && (expected < 0L || size == expected) &&
                    NSFileManager.defaultManager.moveItemAtPath(path, target, null)
                if (continuation.isActive) continuation.resume(received) else if (received) Fs.delete(target)
            }
            continuation.invokeOnCancellation { task.cancel() }
            task.resume()
        }
    }
}
