package com.scd.android

import kotlinx.cinterop.*
import platform.posix.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import platform.Foundation.*
import platform.AVFoundation.*
import platform.VideoToolbox.VTIsHardwareDecodeSupported

@OptIn(ExperimentalForeignApi::class)
object YouTubePictures {
    private fun supported(p: YtPicture): Boolean {
        if (!p.mime.startsWith("video/mp4")) return false
        val fourcc = when {
            "avc1" in p.mime -> return true
            "av01" in p.mime -> "av01"
            "hvc1" in p.mime || "hev1" in p.mime -> "hvc1"
            "vp09" in p.mime || "vp9" in p.mime -> "vp09"
            else -> return false
        }
        return VTIsHardwareDecodeSupported(fourcc.fold(0u) { value, ch -> (value shl 8) or ch.code.toUInt() })
    }

    private val formatLock = Mutex()
    private var lastRequest: Pair<String, Int>? = null
    private var validUntil = 0L
    private var lastFormats = emptyList<YtPicture>()

    suspend fun formats(urn: String): List<YtPicture> = withContext(IoDispatcher) {
        formatLock.withLock {
            val key = urn to Prefs.ytCookies.hashCode()
            val now = nowMillis()
            if (lastRequest == key && now < validUntil) return@withLock lastFormats
            val result = YouTubeImport.client.pictureFormats(urn.removePrefix(YouTubeImport.PREFIX)).filter(::supported)
            lastRequest = key
            lastFormats = result
            validUntil = now + if (result.isEmpty()) 5_000L else 180_000L
            result
        }
    }

    private fun file(urn: String, pinned: Boolean = true): String? {
        val id = urn.removePrefix(YouTubeUrn.PREFIX)
        if (!YouTubeUrn.matches(urn) || !Regex("[A-Za-z0-9_-]{11}").matches(id)) return null
        return if (pinned) Dirs.sub("downloads") + "/" + id + ".video.mp4" else StreamFiles.visualDirectory(urn) + "/youtube.mp4"
    }

    suspend fun saved(urn: String): String? = withContext(IoDispatcher) {
        listOfNotNull(file(urn).takeIf { Downloads.isDownloaded(urn) }, file(urn, false)).firstOrNull(Fs::exists)?.let { NSURL.fileURLWithPath(it).absoluteString }
    }

    fun remove(urn: String) { file(urn)?.let { Fs.delete(it) } }

    suspend fun save(track: Track): Boolean = withContext(IoDispatcher) {
        val pinned = Downloads.isDownloaded(track.urn)
        val target = file(track.urn, pinned) ?: return@withContext false
        val revision = Downloads.videoRevision(track.urn)
        if (Fs.exists(target)) return@withContext true
        Fs.mkdirs(target.substringBeforeLast('/'))
        val cached = file(track.urn, false)
        if (pinned && cached != null && Fs.exists(cached) && Downloads.finishVideoDownload(track.urn, revision, true) {
            NSFileManager.defaultManager.copyItemAtPath(cached, target, null)
        }) return@withContext true
        val tmp = target + "." + NSUUID.UUID().UUIDString + ".part.mp4"
        val manager = NSFileManager.defaultManager
        try {
            for (p in formats(track.urn)) {
                val modes = if (p.length > 0) listOf(true, false) else listOf(false)
                for (ranged in modes) {
                    Fs.delete(tmp)
                    if (!manager.createFileAtPath(tmp, null, null)) return@withContext false
                    if (!writeVideo(p, tmp, ranged)) continue
                    val asset = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(tmp), null)
                    if (asset.tracksWithMediaType(AVMediaTypeVideo).isEmpty()) break
                    return@withContext Downloads.finishVideoDownload(track.urn, revision, pinned) {
                        Fs.exists(target) || manager.moveItemAtPath(tmp, target, null)
                    }
                }
            }
            false
        } finally { Fs.delete(tmp) }
    }

    private suspend fun writeVideo(p: YtPicture, target: String, ranged: Boolean): Boolean {
        var done = 0L
        do {
            currentCoroutineContext().ensureActive()
            val count = if (ranged) minOf(2L * 1024 * 1024, p.length - done) else p.length.takeIf { it > 0 } ?: -1L
            val path = if (ranged) p.url + (if ('?' in p.url) "&" else "?") + "range=$done-" + (done + count - 1) else p.url
            val url = NSURL.URLWithString(path) ?: return false
            val req = NSMutableURLRequest.requestWithURL(url)
            req.setValue(p.userAgent, forHTTPHeaderField = "User-Agent")
            val bytes = suspendCancellableCoroutine<Long> { cont ->
                val task = NSURLSession.sharedSession.downloadTaskWithRequest(req) { temp, response, error ->
                    val http = response as? NSHTTPURLResponse
                    val copied = if (cont.isActive && error == null && http != null && http.statusCode in 200L..299L &&
                        http.MIMEType?.startsWith("text/") != true && temp?.path != null) {
                        appendPart(temp.path!!, target)
                    } else -1L
                    if (cont.isActive) cont.resume(copied)
                }
                cont.invokeOnCancellation { task.cancel() }
                task.resume()
            }
            if (bytes <= 0 || count > 0 && bytes != count) return false
            done += bytes
        } while (p.length > 0 && done < p.length)
        return true
    }

    private fun appendPart(path: String, target: String): Long {
        val input = fopen(path, "rb") ?: return -1L
        try {
            val output = fopen(target, "ab") ?: return -1L
            var count = 0L
            val ok = try {
                ByteArray(65536).usePinned { buf ->
                    while (true) {
                        val n = fread(buf.addressOf(0), 1uL, 65536uL, input)
                        if (n == 0uL || fwrite(buf.addressOf(0), 1uL, n, output) != n) break
                        count += n.toLong()
                    }
                    feof(input) != 0 && ferror(output) == 0
                }
            } finally { if (fclose(output) != 0) count = -1L }
            return if (ok) count else -1L
        } finally { fclose(input) }
    }
}
