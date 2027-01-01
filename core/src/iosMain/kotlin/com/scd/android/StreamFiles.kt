package com.scd.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.*
import platform.AVFoundation.*
import platform.CoreMedia.CMTimeGetSeconds

@OptIn(ExperimentalForeignApi::class)
object StreamFiles {
    private val maintenance = Any()
    private val exts = listOf("mp3", "m4a", "ogg", "flac", "wav")
    private class Fetch(val job: Deferred<String?>, var listeners: Int = 0)
    private val inflight = HashMap<String, Fetch>()
    private val lock = Any()
    private val validated = HashMap<String, Long>()
    private val cachedIndex = HashMap<String, String>()
    private var indexLoaded = false
    private val safeUrnRegex = Regex("[^A-Za-z0-9_-]")
    private val cachedTrackRegex = Regex("^soundcloud_tracks_([0-9]+)\\.(mp3|m4a|ogg|flac|wav)$")

    private val dir: String by lazy {
        val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String
        "${caches ?: Dirs.files}/streams".also { Fs.mkdirs(it) }
    }

    internal fun visualDirectory(urn: String): String = "$dir/visuals/" + base(urn)

    private fun visualFiles(): List<String> = Fs.list("$dir/visuals").flatMap { folder ->
        Fs.list(folder).filterNot { ".part" in it.substringAfterLast('/') }
    }

    private fun base(urn: String) = urn.replace(safeUrnRegex, "_")

    private fun ensureIndexLocked() {
        if (indexLoaded) return
        cachedIndex.clear()
        val files = Fs.list(dir)
        for (path in files) {
            val file = path.substringAfterLast('/')
            val dot = file.lastIndexOf('.')
            if (dot <= 0) continue
            val ext = file.substring(dot + 1)
            if (ext in exts) cachedIndex[file.substring(0, dot)] = path
        }
        indexLoaded = true
    }

    fun cached(urn: String): String? {
        val key = base(urn)
        return locked(lock) {
            ensureIndexLocked()
            cachedIndex[key]
        }
    }

    fun readyCached(urn: String): String? = if (locked(lock) { validated.containsKey(urn) }) cached(urn) else null

    fun readyCached(track: Track): String? = if (locked(lock) { validated[track.urn] == expected(track) }) cached(track.urn) else null

    private fun expected(track: Track): Long = maxOf(track.duration, track.full_duration ?: 0L, DurationCache.get(track.urn))

    fun drop(urn: String) = locked(maintenance) {
        val key = base(urn)
        locked(lock) {
            validated.remove(urn)
            if (indexLoaded) cachedIndex.remove(key)
        }
        ServedQuality.forget(urn)
        Fs.delete(visualDirectory(urn))
        exts.forEach { Fs.delete("$dir/$key.$it") }
    }

    fun cachedTracks(): List<Track> = Fs.list(dir).mapNotNull { path ->
        val file = path.substringAfterLast('/')
        val match = cachedTrackRegex.matchEntire(file) ?: return@mapNotNull null
        val urn = "soundcloud:tracks:${match.groupValues[1]}"
        Track(urn = urn, duration = DurationCache.get(urn))
    }.distinctBy { it.urn }

    suspend fun repairCached(track: Track): RepairOutcome = withContext(IoDispatcher) {
        val path = cached(track.urn) ?: return@withContext RepairOutcome.CLEAN
        inspectCache(track, path, background = true)
    }

    private suspend fun inspectCache(track: Track, path: String, background: Boolean): RepairOutcome {
        fun busy() = background && (track.urn == NowPlaying.urn || locked(lock) { track.urn in inflight })
        if (busy()) return RepairOutcome.REMAINING
        val stamp = fileStamp(path) ?: return RepairOutcome.REMAINING
        val bytes = Fs.readAtomic(path) ?: return RepairOutcome.REMAINING
        val prepared = prepare(track, bytes, existingPath = path) ?: return RepairOutcome.REMAINING
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        return locked(maintenance) {
            if (busy() || fileStamp(path) != stamp || cached(track.urn) != path) return@locked RepairOutcome.REMAINING
            val changed = prepared !== bytes
            if (changed) Fs.writeAtomic(path, prepared)
            locked(lock) { validated[track.urn] = expected(track) }
            if (changed) RepairOutcome.REPAIRED else RepairOutcome.CLEAN
        }
    }

    private fun fileStamp(path: String): Pair<Long, Double>? {
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, null) ?: return null
        val inode = (attrs[NSFileSystemFileNumber] as? NSNumber)?.longLongValue ?: return null
        val date = attrs[NSFileModificationDate] as? NSDate ?: return null
        return inode to date.timeIntervalSince1970
    }

    private suspend fun debugResponse(response: HttpResponse) {
        if (!Prefs.streamDebug || kotlin.coroutines.coroutineContext[PlaybackTransfer] == null) return
        val host = NSURL.URLWithString(response.finalUrl)?.host ?: return
        val quality = Quality.parse(response.header("x-audio-quality"))?.badge.orEmpty()
        withContext(kotlinx.coroutines.Dispatchers.Main) {
            Toasts.show("HTTP ${response.code} @$host $quality".trimEnd())
        }
    }

    private fun qualityFetcher(track: Track): QualityAudioFetcher {
        val unavailable = mutableSetOf<String>()
        return QualityAudioFetcher({ url -> request(url, unavailable) }, ::source) { prepare(track, it) }
    }

    internal fun prepare(track: Track, bytes: ByteArray, existingPath: String? = null): ByteArray? {
        if (!looksLikeAudio(bytes)) return null
        val indexed = AacSeekIndex.normalize(bytes) ?: return null
        val prepared = if (indexed === bytes && ClearMp4.needsRepair(bytes)) bytes.copyOf().also(ClearMp4::repair) else indexed
        val expected = expected(track)
        if (expected <= 45_000L && prepared === bytes) return bytes
        val duration = if (prepared === bytes && existingPath != null) {
            val asset = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(existingPath), null)
            CMTimeGetSeconds(asset.duration).takeIf { it.isFinite() && it > 0 }?.let { (it * 1000).toLong() }
        } else {
            val path = "$dir/probe-${NSUUID().UUIDString}.${extFor(prepared)}"
            try {
                Fs.writeAtomic(path, prepared)
                val options = if (prepared !== bytes) mapOf<Any?, Any?>(AVURLAssetPreferPreciseDurationAndTimingKey to true) else null
                val asset = AVURLAsset.URLAssetWithURL(NSURL.fileURLWithPath(path), options)
                if (prepared !== bytes && asset.tracksWithMediaType(AVMediaTypeAudio).isEmpty()) return null
                CMTimeGetSeconds(asset.duration).takeIf { it.isFinite() && it > 0 }?.let { (it * 1000).toLong() }
            } finally {
                Fs.delete(path)
            }
        }
        if (prepared !== bytes && (duration == null || duration < expected - maxOf(1_000L, expected / 25))) return null
        val rejection = AudioCompleteness.rejection(duration, prepared.size, expected)
        if (rejection != null) Logs.add("stream", "$rejection ${track.urn}")
        return prepared.takeIf { rejection == null }
    }

    private fun audioHosts(service: String): List<String> {
        val main = Endpoints.serviceHosts(service)
        val star = if (Prefs.star) Endpoints.serviceHosts("$service-star") else emptyList()
        val hosts = if (Endpoints.starApiActive) star + main else main + star
        if (Endpoints.relayMode != Endpoints.AUTO) return hosts
        val down = Endpoints.statuses.filter { !it.ok || it.cut }.map { it.node }.toSet()
        return hosts.sortedBy { it.substringAfter('.').substringBefore('.') in down }
    }

    private fun streamUrls(track: Track): List<String> =
        audioHosts("stream").map { "$it/stream/${formEncode(track.urn)}" }

    suspend fun fetchFor(track: Track, above: Quality, wanted: Quality): QualityAudio? = withContext(IoDispatcher) {
        if (Prefs.offline || !isScUrn(track.urn)) return@withContext null
        qualityFetcher(track).fetch(streamUrls(track), storageUrls(track.urn), Quality.parse(track.scdMeta?.storage_quality), wanted, above)
    }

    fun replace(urn: String, bytes: ByteArray, tier: Quality) = locked(maintenance) {
        require(looksLikeAudio(bytes)) { "Invalid audio cache replacement" }
        val key = base(urn)
        val target = "$dir/$key.${extFor(bytes)}"
        Fs.writeAtomic(target, bytes)
        exts.map { "$dir/$key.$it" }.filter { it != target }.forEach { Fs.delete(it) }
        ServedQuality.record(urn, tier)
        locked(lock) {
            validated[urn] = DurationCache.get(urn)
            if (indexLoaded) cachedIndex[key] = target
        }
    }

    suspend fun get(track: Track): String? {
        readyCached(track)?.let { TrackVisuals.afterAudio(track); return it }
        val priority = kotlin.coroutines.coroutineContext[PlaybackTransfer] ?: StreamPrefetch
        val fetch = locked(lock) {
            inflight.getOrPut(track.urn) {
                Fetch(AppScope.scope.async(IoDispatcher + priority, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    cached(track.urn)?.let { path ->
                        if (inspectCache(track, path, background = false) != RepairOutcome.REMAINING) return@async path
                    }
                    val audio = audio(track) ?: return@async null
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val path = "$dir/${base(track.urn)}.${extFor(audio.bytes)}"
                    replace(track.urn, audio.bytes, audio.tier)
                    locked(lock) { validated[track.urn] = expected(track) }
                    prune()
                    path
                })
            }.also { it.listeners++ }
        }
        return try {
            fetch.job.await()?.also { TrackVisuals.afterAudio(track) }
        } finally {
            val unused = locked(lock) {
                fetch.listeners--
                if (fetch.listeners == 0) inflight.remove(track.urn) else null
            }
            unused?.job?.cancel()
        }
    }

    private suspend fun storageSource(track: Track, tier: Quality): Pair<NSURL, Quality>? {
        if (isStorageShort(track.urn)) return null
        val known = Quality.parse(track.scdMeta?.storage_quality)
        if (known != null && known.rank < tier.rank) return null
        val url = storageUrls(track.urn).firstOrNull() ?: return null
        val result = try {
            Http.execute(HttpRequest(url, method = "HEAD", profile = HttpProfile.QUICK, forceNetwork = true))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        if (!result.isSuccessful || !Endpoints.trustedUrl(result.finalUrl)) return null
        val type = result.header("content-type")?.substringBefore(';')?.lowercase() ?: return null
        if (!type.startsWith("audio/") && type != "application/octet-stream") return null
        val actual = Quality.parse(result.header("x-audio-quality")) ?: known ?: return null
        if (actual.rank < tier.rank) return null
        debugResponse(result)
        return NSURL.URLWithString(result.finalUrl)?.let { it to actual }
    }

    suspend fun streamingSource(track: Track): Pair<NSURL, Quality>? = withContext(IoDispatcher) {
        val tier = QualityLadder.allowed(QualityLadder.wanted())
        if (!isScUrn(track.urn) || Prefs.offline || Prefs.eqEnabled ||
            Endpoints.activeNode in ProRelay.nodes ||
            (Prefs.pitchMode == SpeedPitch.MODE_MANUAL && Prefs.pitchSemitones != 0f)) return@withContext null
        fun directUrl(raw: String?): NSURL? {
            val url = raw?.let(NSURL::URLWithString) ?: return null
            val host = url.host?.lowercase() ?: return null
            if (url.scheme != "https" || url.user != null || url.password != null) return null
            return url.takeIf { host.endsWith(".sndcdn.com") || host.endsWith(".soundcloud.cloud") }
        }
        if (Prefs.storageFirst && Endpoints.activeNode !in ProRelay.nodes) {
            storageSource(track, tier)?.let { return@withContext it }
        }
        for (endpoint in streamUrls(track).distinct()) {
            val metadataUrl = QualityLadder.tierUrl(endpoint.replaceFirst("/stream/", "/download/"), tier)
            val result = try {
                val (resolved, headers) = Api.authorizedHeaders(metadataUrl)
                Http.execute(HttpRequest(resolved, headers = headers, profile = HttpProfile.QUICK, forceNetwork = true))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            debugResponse(result)
            if (!result.isSuccessful) continue
            val candidates = Api.parseDownload(result.text())?.candidates.orEmpty()
            val selected = if (Prefs.streamQuality == Prefs.QUALITY_AUTO) {
                val stored = Quality.parse(track.scdMeta?.storage_quality)
                (candidates.mapNotNull { Quality.parse(it.quality) } + listOfNotNull(stored))
                    .filter { it.rank <= tier.rank }.maxByOrNull { it.rank } ?: continue
            } else tier
            for (candidate in candidates) {
                val quality = Quality.parse(candidate.quality) ?: continue
                if (quality != selected) continue
                val target = when (candidate.kind) {
                    "progressive" -> candidate.url
                    "hls" -> candidate.manifest_url
                    else -> null
                } ?: continue
                directUrl(target)?.let { return@withContext it to quality }
            }
        }
        if (!Prefs.storageFirst && Endpoints.activeNode !in ProRelay.nodes) {
            storageSource(track, tier)?.let { return@withContext it }
        }
        if (Prefs.anonFallback) {
            val raw = try {
                ScAnon.sourceUrl(track.urn)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val target = raw?.let { if (HlsSource.isHls(it)) HlsSource.manifest(it) else it }
            directUrl(target)?.let { return@withContext it to Quality.SQ }
        }
        null
    }

    suspend fun bytes(track: Track): ByteArray? = audio(track)?.bytes

    suspend fun audio(track: Track, wanted: Quality = QualityLadder.wanted()): QualityAudio? = withContext(IoDispatcher) {
        if (Prefs.offline) return@withContext null
        if (YouTubeUrn.matches(track.urn)) {
            return@withContext YouTubeImport.fetch(track)?.let { prepare(track, it) }?.let { QualityAudio(it, Quality.SQ) }
        }
        val started = nowMillis()
        val got = qualityFetcher(track).fetch(
            streamUrls(track), storageUrls(track.urn), Quality.parse(track.scdMeta?.storage_quality), wanted,
            storageFirst = Prefs.storageFirst,
        )
            ?: if (isScUrn(track.urn)) {
                val url = try { ScAnon.sourceUrl(track.urn) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
                url?.let { source(it) }?.let { prepare(track, it) }?.let { QualityAudio(it, Quality.SQ) }
            } else null
        got?.also {
            Logs.add("stream", "${track.title.take(24)}: ${it.tier.badge} ${it.bytes.size / 1024}K in ${(nowMillis() - started) / 1000}s")
        }
    }

    private suspend fun source(url: String): ByteArray? {
        if (EncHls.isEnc(url)) {
            return runCatching {
                EncHls.download(url) { part ->
                    val (target, headers) = Api.authorizedHeaders(part)
                    val res = Http.execute(HttpRequest(target, headers = headers, profile = HttpProfile.SLOW, forceNetwork = true))
                    if (!res.isSuccessful) throw kotlinx.io.IOException("encrypted HLS HTTP ${res.code}")
                    res.body
                }.takeIf(::looksLikeAudio)
            }.getOrElse { if (it is CancellationException) throw it; null }
        }
        if (!HlsSource.isHls(url)) return fetch(url)
        val manifest = HlsSource.manifest(url)
        val host = manifest.substringAfter("://").substringBefore('/')
        val body = runCatching {
            HlsSource.download(manifest) { part ->
                val res = Http.execute(HttpRequest(part, headers = listOf("User-Agent" to ScAnon.USER_AGENT), profile = HttpProfile.SLOW, forceNetwork = true))
                if (!res.isSuccessful) throw kotlinx.io.IOException("hls HTTP ${res.code}")
                res.body
            }
        }.getOrElse {
            if (it is CancellationException) throw it
            Logs.add("stream", "hls ${it.message ?: it::class.simpleName} @$host")
            return null
        }
        if (!looksLikeAudio(body)) {
            Logs.add("stream", "hls not audio (${body.size} B) @$host")
            return null
        }
        return body
    }

    @kotlin.concurrent.Volatile
    private var lastGoodStorage: String? = null

    private val storageDown = HashMap<String, Long>()
    private val shortStorageUrns = HashMap<String, Long>()

    fun markStorageShort(urn: String) = locked(lock) {
        if (shortStorageUrns.size > 500) shortStorageUrns.clear()
        shortStorageUrns[urn] = nowMillis()
    }

    private fun isStorageShort(urn: String): Boolean = locked(lock) {
        val at = shortStorageUrns[urn] ?: return@locked false
        if (nowMillis() - at < 15 * 60_000L) return@locked true
        shortStorageUrns.remove(urn)
        false
    }

    fun onNetworkChanged() = locked(lock) {
        lastGoodStorage = null
        storageDown.clear()
    }

    private fun storageCooling(host: String): Boolean = locked(lock) {
        val at = storageDown[host] ?: return@locked false
        nowMillis() - at < 60_000L
    }

    private fun storageUrls(urn: String): List<String> {
        if (!urn.startsWith("soundcloud:tracks:") || isStorageShort(urn)) return emptyList()
        val file = urn.replace(':', '_') + ".m4a"
        val bases = audioHosts("storage")
        return bases.map { "$it/$file" }
            .filter { !storageCooling(it.substringAfter("://").substringBefore('/')) }
            .sortedBy { if (it.substringAfter("://").substringBefore('/') == lastGoodStorage) 0 else 1 }
    }

    private suspend fun fetch(url: String): ByteArray? =
        request(url)?.takeIf { it.isSuccessful && looksLikeAudio(it.body) }?.body

    private suspend fun request(url: String, unavailable: MutableSet<String>? = null): HttpResponse? {
        val (u, h) = Api.authorizedHeaders(url)
        val host = u.substringAfter("://").substringBefore('/')
        if (unavailable?.contains(host) == true) return null
        val storage = host.startsWith("storage")
        val res = runCatching {
            Http.execute(HttpRequest(u, headers = h, profile = HttpProfile.SLOW, forceNetwork = true))
        }.getOrElse {
            if (it is CancellationException) throw it
            val failure = it as? AudioNetworkFailure
            val transfer = it as? AudioTransferFailure
            val failedHost = failure?.host ?: transfer?.host ?: host
            val code = failure?.code ?: transfer?.code
            if (code != null && failedHost == host) unavailable?.add(host)
            val reason = code?.let { value -> "URL $value" } ?: it::class.simpleName
            val via = if (failedHost == host) "" else " via $host"
            Logs.add("stream", "fail $reason @$failedHost$via")
            if (storage && failedHost == host) locked(lock) { storageDown[host] = nowMillis() }
            return null
        }
        if (unavailable != null && res.code != 404) debugResponse(res)
        if (!res.isSuccessful) {
            if (!(storage && res.code == 404)) {
                val finalHost = NSURL.URLWithString(res.finalUrl)?.host ?: host
                val via = if (finalHost == host) "" else " via $host"
                val stage = when {
                    storage -> "storage"
                    url.substringBefore('?').contains("/download/") -> "download"
                    url.substringBefore('?').contains("/stream/") -> "stream"
                    else -> "source"
                }
                Logs.add("stream", "HTTP ${res.code} @$finalHost$via ($stage)")
            }
            if (res.code == 401 && url.contains("/stream/")) SessionState.streamDenied()
            return res
        }
        if (storage && looksLikeAudio(res.body)) {
            lastGoodStorage = host
            locked(lock) { storageDown.remove(host) }
        }
        return res
    }

    fun looksLikeAudio(b: ByteArray): Boolean {
        if (b.size < 8_192) return false
        fun at(i: Int, s: String) = s.indices.all { b[i + it] == s[it].code.toByte() }
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        return at(4, "ftyp") || at(0, "ID3") || at(0, "OggS") || at(0, "RIFF") || at(0, "fLaC") ||
            (b0 == 0xFF && (b1 and 0xE0) == 0xE0)
    }

    fun extFor(b: ByteArray): String {
        fun at(i: Int, s: String) = b.size > i + s.length && s.indices.all { b[i + it] == s[it].code.toByte() }
        return when {
            at(4, "ftyp") -> "m4a"
            at(0, "OggS") -> "ogg"
            at(0, "fLaC") -> "flac"
            at(0, "RIFF") -> "wav"
            else -> "mp3"
        }
    }

    internal fun modified(path: String): Double =
        (NSFileManager.defaultManager.attributesOfItemAtPath(path, null)?.get(NSFileModificationDate) as? NSDate)?.timeIntervalSince1970 ?: 0.0

    fun cacheFiles(): List<String> = Fs.list(dir).filter { path ->
        (path.substringAfterLast('/').startsWith("soundcloud_tracks_") || path.substringAfterLast('/').startsWith("youtube_tracks_")) && exts.any { path.endsWith(".$it") }
    }

    fun cacheSize(): Long = (cacheFiles() + visualFiles()).sumOf(::sizeOf)

    fun sizeOf(path: String): Long =
        (NSFileManager.defaultManager.attributesOfItemAtPath(path, null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L

    suspend fun trim(clear: Boolean = false) = withContext(IoDispatcher) { prune(clear) }

    private fun isClipPath(path: String): Boolean {
        val parent = path.substringBeforeLast('/').substringAfterLast('/')
        val name = path.substringAfterLast('/')
        return parent.endsWith(".videos") || name.endsWith(".mp4") || name.endsWith(".video")
    }

    private fun clipFiles(): List<String> {
        val result = mutableListOf<String>()
        result += visualFiles().filter(::isClipPath)
        val dl = Dirs.sub("downloads")
        Fs.list(dl).forEach { entry ->
            val name = entry.substringAfterLast('/')
            when {
                name.endsWith(".videos") -> result += Fs.list(entry).filterNot { ".part" in it.substringAfterLast('/') }
                name.endsWith(".video.mp4") || name.endsWith(".video") -> if (".part" !in name) result += entry
            }
        }
        return result.distinct()
    }

    fun clipsSizeBytes(): Long = clipFiles().sumOf(::sizeOf)

    fun cachedClipsSizeBytes(): Long = visualFiles().filter(::isClipPath).sumOf(::sizeOf)

    fun clearClips(): Long = locked(maintenance) {
        var freed = 0L
        val parents = mutableSetOf<String>()
        for (path in clipFiles()) {
            val size = sizeOf(path)
            if (Fs.delete(path)) {
                freed += size
                parents += path.substringBeforeLast('/')
            }
        }
        for (parent in parents) {
            if (parent.endsWith(".videos") && Fs.list(parent).isEmpty()) Fs.delete(parent)
        }
        TrackClipControl.clearOverrides()
        freed
    }

    private fun prune(clear: Boolean = false) = locked(maintenance) {
        val files = (cacheFiles() + visualFiles().filterNot(::isClipPath)).map { StreamCacheFile(it, modified(it), sizeOf(it)) }
        val cutoff = Prefs.cacheDays.takeIf { it > 0 }?.let { nowMillis() / 1000.0 - it * 86_400.0 }
        pruneStreamCache(files, Prefs.cacheLimit, cutoff, clear, protected = { path ->
            val key = path.substringAfterLast('/').substringBeforeLast('.')
            path.substringBeforeLast('/') == NowPlaying.urn?.let(::visualDirectory) || key == NowPlaying.urn?.let(::base) || locked(lock) { inflight.keys.any { base(it) == key } }
        }, remove = { path ->
            val removed = Fs.delete(path)
            if (removed && path.substringBeforeLast('/') == dir) {
                val key = path.substringAfterLast('/').substringBeforeLast('.')
                locked(lock) { if (indexLoaded && cachedIndex[key] == path) cachedIndex.remove(key) }
            }
            removed
        })
    }
}
